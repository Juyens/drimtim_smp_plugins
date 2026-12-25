package dev.drimtim.smphotplug;

import dev.drimtim.smphotplug.bridge.PluginWork;
import io.papermc.paper.plugin.configuration.PluginMeta;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarFile;
import java.util.function.BiFunction;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.spigotmc.WatchdogThread;

/**
 * Loads and removes plugins. Everything runs on its own thread, which only borrows the main
 * one for the steps that need it, so the server keeps ticking.
 */
final class Hotplug {

    /** A plugin that was removed and whether its memory was given back. */
    record Removed(String name, WeakReference<ClassLoader> loader, List<WeakReference<ClassLoader>> libraries) {

        static Removed of(Plugin plugin) {
            return new Removed(
                    plugin.getName(),
                    new WeakReference<>(plugin.getClass().getClassLoader()),
                    ServerPlugins.loaders(plugin).stream().map(WeakReference::new).toList());
        }

        /** Its own loader and those of its libraries, as far as they are still in memory. */
        List<ClassLoader> loaders() {
            return libraries.stream().map(WeakReference::get).filter(Objects::nonNull).toList();
        }
    }

    private static final int MAX_ROUNDS = 10;
    private static final int WAIT_SECONDS = 5;
    // Five minutes: more than that is a plugin that hangs, and the watchdog can have it.
    private static final int MAX_WAITS = 60;

    private final Plugin self;
    private final ServerPlugins server;
    private final PermissionLedger permissions;
    private final CommandLedger commands;
    private final RecipeLedger recipes;
    private final Duration grace;
    private final boolean force;
    private final Thread mainThread;
    private final Snapshot startup;
    private final Map<String, Snapshot> snapshots = new HashMap<>();
    private final List<Removed> removed = new CopyOnWriteArrayList<>();
    private long longestPause;
    private boolean hasSystemLibraries;

    Hotplug(
            Plugin self,
            Snapshot startup,
            PermissionLedger permissions,
            CommandLedger commands,
            RecipeLedger recipes,
            Duration grace,
            boolean force) {
        this.self = self;
        this.server = new ServerPlugins(self.getLogger());
        this.startup = startup;
        this.permissions = permissions;
        this.commands = commands;
        this.recipes = recipes;
        this.grace = grace;
        this.force = force;
        this.mainThread = Thread.currentThread();
    }

    ServerPlugins server() {
        return server;
    }

    List<Removed> removed() {
        return removed;
    }

    /** The longest time the last operation held the main thread, in milliseconds. */
    long longestPause() {
        return longestPause;
    }

    void begin() {
        longestPause = 0;
    }

    // Removing

    /** Removes the plugins, given in the order to disable them. */
    Report unload(List<String> names) throws Exception {
        try {
            return remove(names);
        } finally {
            showCommands();
        }
    }

    /** Sends the players the new list of commands: once, as the server builds it in other threads. */
    private void showCommands() throws Exception {
        onMain(() -> {
            server.sendCommands();
            return null;
        });
    }

    private Report remove(List<String> names) throws Exception {
        List<Plugin> plugins = new ArrayList<>();
        Set<ClassLoader> loaders = new HashSet<>();
        for (String name : names) {
            Plugin plugin = find(name);
            plugins.add(plugin);
            loaders.addAll(ServerPlugins.loaders(plugin));
        }
        Ownership owner = new Ownership(loaders);
        List<Object> noted = new ArrayList<>();
        names.forEach(name -> noted.addAll(PluginWork.of(name)));
        PluginThreads threads = new PluginThreads(owner, List.of(mainThread), noted);
        List<Object> working = new ArrayList<>(plugins);
        working.add(noted);
        try {
            working.add(threads.sources(plugins));
        } catch (RuntimeException | LinkageError e) {
            self.getLogger().log(Level.WARNING, "Could not see what the plugins are running", e);
        }
        for (Plugin plugin : plugins) {
            onMain(() -> {
                commands.watch();
                server.disable(plugin, permissions.take(plugin), commands, recipes);
                return null;
            });
        }
        long disabled = System.nanoTime();
        PluginThreads.Outcome outcome;
        try {
            outcome = threads.end(working, server.roots(), grace, force);
        } catch (RuntimeException | LinkageError e) {
            // Half removed would be worse than going on, and what still runs is told anyway.
            self.getLogger().log(Level.WARNING, "Could not end all the work of the plugins", e);
            outcome = threads.running();
        }
        List<String> closed = threads.closeResources();
        if (!closed.isEmpty()) {
            self.getLogger().info("Closed what was left open: " + String.join(", ", closed));
        }
        // Java lets a library of the system be loaded again only when the old copy is gone.
        hasSystemLibraries = loaders.stream().anyMatch(ServerPlugins::hasSystemLibraries);
        onMain(() -> {
            // Again, as something that was still running could have registered more meanwhile.
            plugins.forEach(plugin -> server.remove(plugin, permissions.take(plugin), recipes));
            server.refreshHelp();
            return null;
        });
        if (!outcome.alive().isEmpty()) {
            outcome = threads.endAgain(outcome, force);
        }
        int emptied = names.stream().mapToInt(PluginWork::forget).sum();
        if (emptied > 0) {
            self.getLogger().info("Cancelled " + emptied + " things that were waiting to run later");
        }
        noted.clear();
        plugins.forEach(plugin -> removed.add(Removed.of(plugin)));
        plugins.clear();
        working.clear();
        loaders.clear();
        long ended = System.nanoTime();
        Report report = clean(names, owner, outcome);
        self.getLogger()
                .info("Ending the work of " + String.join(", ", names) + " took " + (ended - disabled) / 1_000_000
                        + " ms and cleaning " + (System.nanoTime() - ended) / 1_000_000 + " ms");
        return report;
    }

    private Report clean(List<String> names, Ownership owner, PluginThreads.Outcome outcome) throws Exception {
        Snapshot snapshot = snapshots.getOrDefault(names.getLast(), startup);
        startup.forget(owner);
        names.forEach(snapshots::remove);
        snapshots.values().forEach(other -> other.forget(owner));
        snapshot.forget(owner);
        snapshots.values().forEach(Snapshot::refresh);
        startup.refresh();
        snapshot.refresh();

        List<Snapshot> others = new ArrayList<>(snapshots.values());
        others.add(startup);
        Runnable nothing = Hotplug::doNothing;
        List<ClassLoader> gone = new ArrayList<>();
        removed.forEach(plugin -> gone.addAll(plugin.loaders()));
        gone.removeIf(owner::owns);
        Cleaner cleaner = new Cleaner(owner, new Ownership(gone), snapshot, others, List.of(self, nothing));
        Set<String> left = tidy(cleaner);
        onMain(() -> {
            // Entries of commands that only went away while cleaning.
            server.refreshHelp();
            return null;
        });
        List<String> worlds = onMain(() -> server.worldsMadeBy(owner));
        Set<String> pending = withoutWorlds(left, worlds);
        if (!cleaner.isComplete()) {
            self.getLogger().warning("There was not enough free memory to look everywhere for what is left.");
        }
        return new Report(names, outcome, pending, pending.isEmpty() ? Set.of() : cleaner.keepers(), worlds, cleaner.actions());
    }

    /** What holds a plugin through a world is said once, with the name of the world. */
    private static Set<String> withoutWorlds(Set<String> holders, List<String> worlds) {
        Set<String> others = new TreeSet<>(holders);
        if (!worlds.isEmpty()) {
            others.removeIf(holder -> holder.contains(".generator in ") || holder.contains(".biomeProvider in "));
        }
        return others;
    }

    /** The worlds that stay without their terrain if the plugins leave. */
    List<String> worldsOf(List<String> names) throws Exception {
        Set<ClassLoader> loaders = new HashSet<>();
        for (String name : names) {
            loaders.addAll(ServerPlugins.loaders(find(name)));
        }
        return onMain(() -> server.worldsMadeBy(new Ownership(loaders)));
    }

    private List<Cleaner.Finding> search(Cleaner cleaner) {
        List<Cleaner.Finding> findings = cleaner.find(server.roots());
        if (cleaner.isComplete()) {
            return findings;
        }
        // Most of what looks used is garbage that nobody has collected yet.
        Jvm.collectGarbage();
        return cleaner.find(server.roots());
    }

    /** Undoes what leads to the plugins, round after round. Returns what it does not know how to undo. */
    private Set<String> tidy(Cleaner cleaner) throws Exception {
        Set<String> left = Set.of();
        for (int round = 0; round < MAX_ROUNDS; round++) {
            List<Cleaner.Finding> findings = search(cleaner);
            if (findings.isEmpty()) {
                left = Set.of();
                break;
            }
            Cleaner.Result result = onMain(() -> cleaner.apply(findings));
            left = result.left();
            // The server also drops things by itself, so an empty round is given another chance.
            if (result.fixed() == 0 && round > 1) {
                break;
            }
        }
        return left;
    }

    private static void doNothing() {}

    /**
     * The removed plugins that did not leave, and why. The worlds are those that need them, each
     * with the reason why it could not be closed.
     */
    record Remaining(
            List<String> plugins,
            Set<String> holders,
            Set<String> keepers,
            Map<String, String> worlds,
            Set<String> threads,
            List<String> closed,
            boolean isSure) {}

    /**
     * Tries again to let go of everything that was removed, and frees memory to know for sure
     * what is gone, which pauses the server.
     */
    Remaining retry() throws Exception {
        List<String> closed = new ArrayList<>();
        Map<String, String> open = new LinkedHashMap<>();
        freeMemory();
        // Each step on its own: what it uses to look for the plugins must not be what keeps them.
        if (!loadersInMemory().isEmpty()) {
            closeWorlds(closed, open);
            if (open.isEmpty()) {
                // Through an open world everything is still in use, so it would search for nothing.
                tidyLeftovers();
            }
            Remains.emptyCaches(new Ownership(loadersInMemory()));
            freeMemory();
        }
        if (!loadersInMemory().isEmpty()) {
            new PluginThreads(new Ownership(loadersInMemory()), List.of(mainThread)).endHidden(server.roots());
            PluginThreads.renewIdle();
            freeMemory();
        }
        List<String> names = removed.stream()
                .filter(plugin -> plugin.loader.get() != null)
                .map(Removed::name)
                .distinct()
                .toList();
        if (names.isEmpty()) {
            return new Remaining(names, Set.of(), Set.of(), Map.of(), Set.of(), closed, true);
        }
        Ownership owner = new Ownership(loadersInMemory());
        Cleaner cleaner = new Cleaner(owner, new Ownership(List.of()), startup, snapshots.values(), List.of());
        Set<String> holders = withoutWorlds(Remains.holders(owner, cleaner, server.roots()), List.copyOf(open.keySet()));
        Set<String> threads = new PluginThreads(owner, List.of(mainThread)).running().alive();
        return new Remaining(
                names,
                holders,
                holders.isEmpty() ? Set.of() : cleaner.keepers(),
                open,
                threads,
                closed,
                cleaner.isComplete());
    }

    private void closeWorlds(List<String> closed, Map<String, String> open) throws Exception {
        Ownership owner = new Ownership(loadersInMemory());
        for (String world : onMain(() -> server.worldsMadeBy(owner))) {
            String reason = onMain(() -> server.closeWorld(world));
            if (reason == null) {
                closed.add(world);
            } else {
                open.put(world, reason);
            }
        }
    }

    private void tidyLeftovers() throws Exception {
        startup.refresh();
        snapshots.values().forEach(Snapshot::refresh);
        Runnable nothing = Hotplug::doNothing;
        tidy(new Cleaner(
                new Ownership(loadersInMemory()),
                new Ownership(List.of()),
                startup,
                snapshots.values(),
                List.of(self, nothing)));
    }

    private static void freeMemory() throws InterruptedException {
        for (int i = 0; i < 2; i++) {
            Jvm.collectGarbage();
            Thread.sleep(100);
        }
    }

    private List<ClassLoader> loadersInMemory() {
        return removed.stream()
                .filter(plugin -> plugin.loader.get() != null)
                .flatMap(plugin -> plugin.loaders().stream())
                .toList();
    }

    // Adding

    /** A plugin whose onLoad already ran. */
    private record Created(String name, JavaPlugin plugin, ServerPlugins.Prepared prepared) {}

    /** How a start went: what runs, why the rest does not and what only a restart can give. */
    record Started(List<String> loaded, Map<String, String> failed, Set<String> startupOnly) {}

    /**
     * Loads the jars, those that others need first. As when the server starts, onLoad of all of
     * them goes before any onEnable: some only accept what others register in between.
     */
    Started load(Map<String, Path> files) throws Exception {
        try {
            return add(files);
        } finally {
            showCommands();
        }
    }

    private Started add(Map<String, Path> files) throws InterruptedException {
        Started started = new Started(new ArrayList<>(), new LinkedHashMap<>(), new TreeSet<>());
        List<Created> created = new ArrayList<>();
        Map<PluginMeta, Path> metas = new LinkedHashMap<>();
        files.forEach((name, file) -> {
            PluginMeta meta = ServerPlugins.meta(file);
            if (meta == null) {
                started.failed.put(name, "its jar cannot be read");
            } else {
                metas.put(meta, file);
            }
        });
        for (PluginMeta meta : LoadOrder.sort(List.copyOf(metas.keySet()))) {
            attempt(meta.getName(), started.failed, () -> created.add(create(metas.get(meta))));
        }
        // As the server does at startup: all exist before any prepares, and all prepare before any starts.
        for (Created plugin : List.copyOf(created)) {
            attempt(plugin.name, started.failed, () -> onMain(() -> {
                server.load(plugin.prepared, plugin.plugin);
                return null;
            }));
            if (started.failed.containsKey(plugin.name)) {
                created.remove(plugin);
                attempt(plugin.name, new LinkedHashMap<>(), () -> remove(List.of(plugin.name)));
            }
        }
        for (Created plugin : created) {
            attempt(plugin.name, started.failed, () -> {
                started.startupOnly.addAll(enable(plugin));
                return started.loaded.add(plugin.name);
            });
        }
        return started;
    }

    private Created create(Path file) throws Exception {
        ServerPlugins.Prepared prepared = server.prepare(file);
        String name = prepared.plugin().getMeta().getName();
        if (onMain(() -> Bukkit.getPluginManager().getPlugin(name)) != null) {
            prepared.plugin().file().close();
            throw new InvalidPluginException(name + " is already loaded");
        }
        snapshots.put(name, Snapshot.take(server.roots(), ServerPlugins.serverLoader(), false));
        JavaPlugin plugin;
        try {
            plugin = onMain(() -> server.create(prepared));
        } catch (Exception e) {
            snapshots.remove(name);
            throw e;
        }
        // Reading the classes is most of the time a plugin takes to start.
        readClasses(file, plugin.getClass().getClassLoader());
        return new Created(name, plugin, prepared);
    }

    private Set<String> enable(Created created) throws Exception {
        JavaPlugin plugin = created.plugin;
        boolean isEnabled = onMain(() -> {
            commands.watch();
            ServerPlugins.waitForCommandBuilder();
            recipes.ignoreNew();
            server.enable(plugin);
            server.refreshHelp();
            return plugin.isEnabled();
        });
        if (!isEnabled) {
            remove(List.of(created.name));
            throw new InvalidPluginException("it turned itself off while starting; the console says why");
        }
        return onMain(() -> server.startupOnly(plugin));
    }

    private static void readClasses(Path file, ClassLoader loader) throws IOException {
        try (JarFile jar = new JarFile(file.toFile())) {
            jar.stream()
                    .map(entry -> entry.getName())
                    .filter(name -> name.endsWith(".class") && !name.startsWith("META-INF/"))
                    .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                    .forEach(name -> readClass(name, loader));
        }
    }

    private static void readClass(String name, ClassLoader loader) {
        try {
            Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            // Made for a plugin or a version that is not here; the plugin will not use it either.
        }
    }

    /** The old plugins and the new ones. */
    record Reloaded(Report report, Started started) {}

    /** Replaces the plugins with what their jars have now, dependents last. */
    Reloaded reload(List<String> names) throws Exception {
        Map<String, Path> files = new LinkedHashMap<>();
        Map<String, Path> jars = ServerPlugins.jars();
        for (String name : names.reversed()) {
            File current = ServerPlugins.jar(find(name));
            Path file = jars.getOrDefault(name, current.toPath());
            if (!Files.isRegularFile(file)) {
                throw new InvalidPluginException("the jar of " + name + " is gone");
            }
            files.put(name, file);
        }
        try {
            return replace(names, files);
        } finally {
            showCommands();
        }
    }

    private Reloaded replace(List<String> names, Map<String, Path> files) throws Exception {
        Report report = remove(names);
        if (!report.threads().alive().isEmpty()) {
            // Two copies writing the same files would damage them.
            Map<String, String> failed = new LinkedHashMap<>();
            files.keySet().forEach(name -> failed.put(name, "the old one is still running"));
            return new Reloaded(report, new Started(List.of(), failed, Set.of()));
        }
        if (hasSystemLibraries) {
            freeMemory();
        }
        return new Reloaded(report, add(files));
    }

    /** The jars of the plugins that these need and that are not running, as far as they are in the folder. */
    Map<String, Path> missingFor(Map<String, Path> files) throws Exception {
        return find(files, Dependencies::missing);
    }

    /** The same for those that they only say to use. */
    Map<String, Path> optionalFor(Map<String, Path> files) throws Exception {
        return find(files, Dependencies::optional);
    }

    private Map<String, Path> find(
            Map<String, Path> files, BiFunction<Dependencies, List<PluginMeta>, List<PluginMeta>> search)
            throws Exception {
        Map<PluginMeta, Path> available = new LinkedHashMap<>();
        ServerPlugins.jars().values().forEach(jar -> addMeta(jar, available));
        Map<PluginMeta, Path> chosen = new LinkedHashMap<>();
        files.values().forEach(jar -> addMeta(jar, chosen));
        List<PluginMeta> plugins = onMain(() -> search.apply(
                new Dependencies(available.keySet(), name -> Bukkit.getPluginManager().getPlugin(name) != null),
                List.copyOf(chosen.keySet())));
        Map<String, Path> found = new LinkedHashMap<>();
        plugins.forEach(plugin -> found.put(plugin.getName(), available.get(plugin)));
        return found;
    }

    private static void addMeta(Path jar, Map<PluginMeta, Path> metas) {
        PluginMeta meta = ServerPlugins.meta(jar);
        if (meta != null) {
            metas.put(meta, jar);
        }
    }

    /** The running plugins that one needs, those that others depend on first. */
    List<String> needs(String name) throws Exception {
        Path jar = ServerPlugins.jars().get(name);
        PluginMeta meta = jar == null ? null : ServerPlugins.meta(jar);
        List<String> needs = new ArrayList<>();
        for (String need : meta == null ? List.<String>of() : meta.getPluginDependencies()) {
            Plugin plugin = onMain(() -> Bukkit.getPluginManager().getPlugin(need));
            if (plugin != null) {
                for (String deeper : needs(plugin.getName())) {
                    if (!needs.contains(deeper)) {
                        needs.add(deeper);
                    }
                }
                if (!needs.contains(plugin.getName())) {
                    needs.add(plugin.getName());
                }
            }
        }
        return needs;
    }

    /** What has to be restarted for the plugin to start along with the ones it needs. */
    List<String> withNeeds(String name) throws Exception {
        List<String> names = new ArrayList<>();
        List<String> roots = new ArrayList<>(needs(name));
        if (onMain(() -> Bukkit.getPluginManager().getPlugin(name)) != null) {
            roots.add(name);
        }
        for (String root : roots) {
            for (String other : withDependents(root)) {
                // The last mention is the right place: after everything that uses it.
                names.remove(other);
                names.add(other);
            }
        }
        return names;
    }

    /** Restarts the plugin together with the ones it needs, also when it is not running yet. */
    Reloaded reloadWithNeeds(String name, List<String> names) throws Exception {
        Map<String, Path> files = new LinkedHashMap<>();
        Map<String, Path> jars = ServerPlugins.jars();
        for (String other : names.reversed()) {
            files.put(other, jars.getOrDefault(other, ServerPlugins.jar(find(other)).toPath()));
        }
        if (!files.containsKey(name)) {
            files.put(name, jars.get(name));
        }
        try {
            return replace(names, files);
        } finally {
            showCommands();
        }
    }

    private void attempt(String name, Map<String, String> failed, Callable<?> step) throws InterruptedException {
        try {
            step.call();
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            self.getLogger().log(Level.SEVERE, "Could not load " + name, e);
            failed.put(name, reason(e));
        }
    }

    /** The plugin and everything that has to go with it, in the order to disable them. */
    List<String> withDependents(String name) throws Exception {
        Plugin plugin = find(name);
        List<String> names = new ArrayList<>();
        onMain(() -> server.dependents(plugin)).forEach(other -> names.add(other.getName()));
        names.add(plugin.getName());
        return names;
    }

    private Plugin find(String name) throws Exception {
        Plugin plugin = onMain(() -> Bukkit.getPluginManager().getPlugin(name));
        if (plugin == null) {
            throw new InvalidPluginException(name + " is not loaded");
        }
        return plugin;
    }

    static String reason(Throwable error) {
        Throwable cause = error;
        while (cause.getMessage() == null && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    /** Paper kills a server that does not tick for a minute, and some plugins start slower. */
    private static <T> T finish(Future<T> step) throws InterruptedException, ExecutionException {
        for (int i = 0; i < MAX_WAITS; i++) {
            try {
                return step.get(WAIT_SECONDS, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                WatchdogThread.tick();
                Players.keepConnected();
            }
        }
        return step.get();
    }

    private <T> T onMain(Callable<T> work) throws Exception {
        // The server may remember its last task for long, and with it the plugin inside.
        AtomicReference<Callable<T>> step = new AtomicReference<>(work);
        try {
            return finish(Bukkit.getScheduler()
                    .callSyncMethod(self, () -> {
                        long start = System.nanoTime();
                        try {
                            return step.getAndSet(null).call();
                        } finally {
                            longestPause = Math.max(longestPause, (System.nanoTime() - start) / 1_000_000);
                        }
                    }));
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }
}
