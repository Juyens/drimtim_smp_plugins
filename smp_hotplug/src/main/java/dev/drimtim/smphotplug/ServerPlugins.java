package dev.drimtim.smphotplug;

import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.PaperCommands;
import io.papermc.paper.command.brigadier.ShadowBrigNode;
import io.papermc.paper.command.brigadier.bukkit.BukkitCommandNode;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.bootstrap.PluginBootstrapContextImpl;
import io.papermc.paper.plugin.configuration.PluginMeta;
import io.papermc.paper.plugin.entrypoint.Entrypoint;
import io.papermc.paper.plugin.entrypoint.EntrypointHandler;
import io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler;
import io.papermc.paper.plugin.entrypoint.dependency.DependencyContextHolder;
import io.papermc.paper.plugin.entrypoint.dependency.MetaDependencyTree;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventOwner;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventRunner;
import io.papermc.paper.plugin.lifecycle.event.registrar.RegistrarEventImpl;
import io.papermc.paper.plugin.lifecycle.event.registrar.ReloadableRegistrarEvent;
import io.papermc.paper.plugin.lifecycle.event.types.AbstractLifecycleEventType;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEventType;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.plugin.manager.PaperPluginManagerImpl;
import io.papermc.paper.plugin.provider.PluginProvider;
import io.papermc.paper.plugin.entrypoint.classloader.group.PaperPluginClassLoaderStorage;
import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import io.papermc.paper.plugin.provider.classloader.PaperClassLoaderStorage;
import io.papermc.paper.plugin.provider.source.FileProviderSource;
import io.papermc.paper.plugin.provider.type.PluginFileType;
import io.papermc.paper.plugin.provider.type.spigot.SpigotPluginProvider;
import io.papermc.paper.plugin.storage.ServerPluginProviderStorage;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.help.CommandAliasHelpTopic;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.help.GenericCommandHelpTopic;
import org.bukkit.help.IndexHelpTopic;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.java.LibraryLoader;

/** Paper's own lists of plugins, which it only fills at startup and never cleans. */
final class ServerPlugins {

    /** A jar that was read and checked, ready to become a plugin. */
    // Commands nested deeper than this are told apart by what they have above.
    private static final int MAX_COMMAND_DEPTH = 6;

    record Prepared(PluginProvider<JavaPlugin> plugin, PluginProvider<PluginBootstrap> bootstrap) {}

    private final Logger logger;
    private final CraftServer server = (CraftServer) Bukkit.getServer();
    private final PaperPluginManagerImpl manager = PaperPluginManagerImpl.getInstance();
    private final Object instances = read(PaperPluginManagerImpl.class, "instanceManager", manager);

    ServerPlugins(Logger logger) {
        this.logger = logger;
    }

    /** Where to start looking for what the server keeps about its plugins. */
    List<Object> roots() {
        List<Object> roots = new ArrayList<>(List.of(server, manager, Bukkit.getPluginManager(), server.getServer()));
        roots.addAll(Threads.all());
        return roots;
    }

    static ClassLoader serverLoader() {
        return MinecraftServer.class.getClassLoader();
    }

    // Reading

    static Path folder() {
        return Bukkit.getPluginsFolder().toPath();
    }

    /** The jars in the plugins folder by the name of the plugin in them; the newest one wins. */
    static Map<String, Path> jars() throws IOException {
        Map<String, Path> jars = new LinkedHashMap<>();
        try (var files = Files.list(folder())) {
            List<Path> oldestFirst = files.filter(file -> file.toString().endsWith(".jar"))
                    .sorted(Comparator.comparingLong(file -> file.toFile().lastModified()))
                    .toList();
            for (Path file : oldestFirst) {
                PluginMeta meta = meta(file);
                if (meta != null) {
                    jars.remove(meta.getName());
                    jars.put(meta.getName(), file);
                }
            }
        }
        return jars;
    }

    static PluginMeta meta(Path file) {
        try (JarFile jar = new JarFile(file.toFile())) {
            PluginFileType<?, ?> type = PluginFileType.guessType(jar);
            return type == null ? null : type.getConfig(jar);
        } catch (Exception e) {
            // A jar that is broken or still being copied is not a plugin yet.
            return null;
        }
    }

    static Set<ClassLoader> loaders(Plugin plugin) {
        Set<ClassLoader> loaders = new HashSet<>();
        ClassLoader loader = plugin.getClass().getClassLoader();
        loaders.add(loader);
        if (loader instanceof ConfiguredPluginClassLoader
                && read(loader.getClass(), "libraryLoader", loader) instanceof ClassLoader libraries) {
            loaders.add(libraries);
        }
        return loaders;
    }

    /** Whether it loaded code of the system, such as a .dll or a .so. */
    static boolean hasSystemLibraries(ClassLoader loader) {
        try {
            // Reflection hides the fields of class loaders.
            Class<?> type = Class.forName("jdk.internal.loader.NativeLibraries");
            Object libraries = Memory.lookup().findGetter(ClassLoader.class, "libraries", type).invoke(loader);
            return !((Map<?, ?>) read(type, "libraries", libraries)).isEmpty();
        } catch (Throwable e) {
            throw new IllegalStateException("This Java keeps its libraries elsewhere", e);
        }
    }

    /** The plugins that need this one or already use its classes, directly or through others. */
    List<Plugin> dependents(Plugin plugin) {
        List<Plugin> ordered = new ArrayList<>();
        addDependents(plugin, ordered, new HashSet<>(Set.of(plugin)));
        ordered.remove(plugin);
        return ordered;
    }

    private void addDependents(Plugin plugin, List<Plugin> ordered, Set<Plugin> seen) {
        Set<String> names = new HashSet<>(plugin.getPluginMeta().getProvidedPlugins());
        names.add(plugin.getName());
        Set<ClassLoader> targets = loaders(plugin);
        for (Plugin other : Bukkit.getPluginManager().getPlugins()) {
            boolean needs = other.getPluginMeta().getPluginDependencies().stream().anyMatch(names::contains);
            if (!seen.contains(other) && other != plugin && (needs || uses(other, targets)) && seen.add(other)) {
                addDependents(other, ordered, seen);
            }
        }
        // After everything that depends on it, so the list can be unloaded in order.
        ordered.add(plugin);
    }

    private static boolean uses(Plugin plugin, Set<ClassLoader> targets) {
        for (ClassLoader loader : loaders(plugin)) {
            for (Class<?> type : Jvm.usedClasses(loader)) {
                if (type.getClassLoader() != null && targets.contains(type.getClassLoader())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Saves and closes a world when nobody is in it. Returns why not, or null when it is closed. */
    String closeWorld(String name) {
        World world = server.getWorld(name);
        if (world == null) {
            return null;
        }
        if (world == server.getWorlds().getFirst()) {
            return "it is the main world, which only closes with the server";
        }
        if (!world.getPlayers().isEmpty()) {
            return "there are players in it (%s); when they leave, use /hotplug check again"
                    .formatted(String.join(", ", world.getPlayers().stream().map(Player::getName).toList()));
        }
        return server.unloadWorld(world, true) ? null : "the server or a plugin did not let it close";
    }

    /** The worlds whose terrain the plugin makes. They cannot change that while they are loaded. */
    List<String> worldsMadeBy(Ownership owner) {
        List<String> worlds = new ArrayList<>();
        for (World world : server.getWorlds()) {
            Object inner = ((CraftWorld) world).getHandle().generator;
            if (owner.owns(inner) || owner.owns(world.getGenerator()) || owner.owns(world.getBiomeProvider())) {
                worlds.add(world.getName());
            }
        }
        return worlds;
    }

    // Unloading

    /** Ends what the plugin does on the main thread. Its classes stay available for its threads. */
    void disable(Plugin plugin, Set<String> permissions, CommandLedger commands, RecipeLedger recipes) {
        if (plugin.isEnabled()) {
            plugin.getLogger().info("Disabling " + plugin.getPluginMeta().getDisplayName());
            attempt(plugin, "disabling it", () -> new PluginDisableEvent(plugin).callEvent());
            attempt(plugin, "disabling it", () -> call(JavaPlugin.class, "setEnabled", plugin, boolean.class, false));
        }
        instances(plugin).forEach(this::forget);
        attempt(plugin, "removing its commands", () -> removeCommands(plugin, commands));
        attempt(plugin, "removing its permissions", () -> removePermissions(permissions));
        attempt(plugin, "removing its recipes", () -> recipes.remove(plugin, server));
        attempt(plugin, "removing what it gave to players", () -> {
            for (Player player : server.getOnlinePlayers()) {
                for (PermissionAttachmentInfo info : List.copyOf(player.getEffectivePermissions())) {
                    PermissionAttachment attachment = info.getAttachment();
                    if (attachment != null && attachment.getPlugin() == plugin) {
                        attachment.remove();
                    }
                }
            }
        });
    }

    /** Some plugins make another object of themselves, and use that one to register things. */
    private Set<Plugin> instances(Plugin plugin) {
        Set<Plugin> instances = new HashSet<>(Set.of(plugin));
        for (HandlerList handlers : HandlerList.getHandlerLists()) {
            for (RegisteredListener listener : handlers.getRegisteredListeners()) {
                instances.add(listener.getPlugin());
            }
        }
        server.getScheduler().getPendingTasks().forEach(task -> instances.add(task.getOwner()));
        instances.removeIf(other -> !isSame(other, plugin));
        return instances;
    }

    private static boolean isSame(Plugin one, Plugin other) {
        return one == other || one != null && one.getName().equals(other.getName());
    }

    /** Everything the server has under the name of a plugin and can drop by itself. */
    private void forget(Plugin plugin) {
        attempt(plugin, "cancelling its tasks", () -> server.getScheduler().cancelTasks(plugin));
        attempt(plugin, "cancelling its tasks", () -> server.getGlobalRegionScheduler().cancelTasks(plugin));
        attempt(plugin, "cancelling its tasks", () -> server.getAsyncScheduler().cancelTasks(plugin));
        attempt(plugin, "removing its services", () -> server.getServicesManager().unregisterAll(plugin));
        attempt(plugin, "removing its events", () -> HandlerList.unregisterAll(plugin));
        attempt(plugin, "removing its events", () -> LifecycleEventRunner.INSTANCE.unregisterAllEventHandlersFor(plugin));
        attempt(plugin, "removing its channels", () -> {
            server.getMessenger().unregisterIncomingPluginChannel(plugin);
            server.getMessenger().unregisterOutgoingPluginChannel(plugin);
        });
        attempt(plugin, "releasing its chunks", () -> {
            for (World world : server.getWorlds()) {
                world.removePluginChunkTickets(plugin);
            }
        });
        // A new copy would take what the old one left on a player for its own.
        attempt(plugin, "removing its data from players and worlds", () -> {
            server.getEntityMetadata().removeAll(plugin);
            server.getPlayerMetadata().removeAll(plugin);
            server.getWorldMetadata().removeAll(plugin);
            for (World world : server.getWorlds()) {
                ((CraftWorld) world).getBlockMetadata().removeAll(plugin);
            }
        });
    }

    /** Takes the plugin out of the server's lists and closes its jar. */
    void remove(Plugin plugin, Set<String> permissions, RecipeLedger recipes) {
        PluginMeta meta = plugin.getPluginMeta();
        // What was still running could have asked for more in the meantime.
        for (Plugin instance : instances(plugin)) {
            attempt(plugin, "removing its events", () -> HandlerList.unregisterAll(instance));
            attempt(plugin, "cancelling its tasks", () -> server.getScheduler().cancelTasks(instance));
        }
        attempt(plugin, "removing its permissions", () -> removePermissions(permissions));
        attempt(plugin, "removing its recipes", () -> recipes.remove(plugin, server));
        attempt(plugin, "flushing the log", io.papermc.paper.FeatureHooks::flushAsyncAppenders);
        attempt(plugin, "removing it from the plugin list", () -> {
            PaperInstances lists = lists();
            lists.plugins.removeIf(other -> other == plugin);
            lists.names.values().removeIf(other -> other == plugin);
            lists.tree.remove(meta);
        });
        for (Entrypoint<?> entrypoint : List.of(Entrypoint.PLUGIN, Entrypoint.BOOTSTRAPPER)) {
            attempt(plugin, "removing its jar from the server", () -> forgetProvider(entrypoint, meta));
        }
        if (plugin.getClass().getClassLoader() instanceof ConfiguredPluginClassLoader loader) {
            attempt(plugin, "closing its jar", () -> close(loader));
            attempt(plugin, "closing its jar", () -> PaperClassLoaderStorage.instance().unregisterClassloader(loader));
        }
    }

    private static void close(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void forgetProvider(Entrypoint<?> entrypoint, PluginMeta meta) {
        Iterator<? extends PluginProvider<?>> providers =
                LaunchEntryPointHandler.INSTANCE.get(entrypoint).getRegisteredProviders().iterator();
        while (providers.hasNext()) {
            PluginProvider<?> provider = providers.next();
            if (provider.getMeta().getName().equals(meta.getName())) {
                providers.remove();
                close(provider.file());
            }
        }
    }

    private void removeCommands(Plugin plugin, CommandLedger ledger) {
        waitForCommandBuilder();
        Ownership owner = new Ownership(loaders(plugin));
        Memory memory = new Memory();
        Map<String, Command> commands = server.getCommandMap().getKnownCommands();
        RootCommandNode<CommandSourceStack> root = CommandLedger.root();
        List<String> removed = new ArrayList<>();
        for (CommandNode<CommandSourceStack> node : List.copyOf(root.getChildren())) {
            if (belongs(node, plugin, owner, memory)) {
                Command command = commands.get(node.getName());
                if (command != null) {
                    // One without a list of aliases cannot even be unregistered.
                    try {
                        command.unregister(server.getCommandMap());
                    } catch (RuntimeException | LinkageError e) {
                        // It leaves the server's list below anyway.
                    }
                }
                root.removeCommand(node.getName());
                removed.add(node.getName());
            }
        }
        ledger.undo(plugin.getName(), node -> belongs(node, plugin, owner, memory)).forEach((name, node) -> {
            if (root.getChild(name) == null) {
                root.addChild(node);
                if (command(node) != null) {
                    command(node).register(server.getCommandMap());
                }
            }
        });
        // Nobody saw who had these before, but the server has them under their full name too.
        for (String name : removed) {
            if (name.contains(":") || root.getChild(name) != null) {
                continue;
            }
            for (String full : List.copyOf(commands.keySet())) {
                if (full.endsWith(":" + name)) {
                    commands.put(name, commands.get(full));
                    break;
                }
            }
        }
        server.getHelpMap()
                .getHelpTopics()
                .removeIf(topic -> owner.owns(topic)
                        || topic.getName().equals(plugin.getName())
                        || topic.getName().startsWith("/") && removed.contains(topic.getName().substring(1)));
    }

    /** The name of the plugin that registered a command, null for those of the server. */
    static String commandOwner(CommandNode<CommandSourceStack> node) {
        PluginMeta meta = node.apiCommandMeta == null ? null : node.apiCommandMeta.pluginMeta();
        if (meta != null) {
            return meta.getName();
        }
        return command(node) instanceof PluginIdentifiableCommand own && own.getPlugin() != null
                ? own.getPlugin().getName()
                : null;
    }

    private static boolean belongs(
            CommandNode<CommandSourceStack> node, Plugin plugin, Ownership owner, Memory memory) {
        PluginMeta meta = node.apiCommandMeta == null ? null : node.apiCommandMeta.pluginMeta();
        return meta != null && meta.getName().equals(plugin.getName())
                || command(node) instanceof PluginIdentifiableCommand own && isSame(own.getPlugin(), plugin)
                || owner.owns(command(node))
                || leadsTo(node, plugin, owner, memory, 0);
    }

    /** Libraries put copies of the commands in the server's own list, without saying whose they are. */
    private static boolean leadsTo(CommandNode<?> node, Plugin plugin, Ownership owner, Memory memory, int depth) {
        if (depth > MAX_COMMAND_DEPTH) {
            return false;
        }
        List<Object> parts = new ArrayList<>(Arrays.asList(node.getCommand(), node.getRequirement()));
        CommandNode<?> real = node;
        if (node instanceof ShadowBrigNode shadow) {
            real = shadow.getHandle();
            parts.addAll(Arrays.asList(real.getCommand(), real.getRequirement()));
        }
        if (real instanceof ArgumentCommandNode<?, ?> argument) {
            parts.addAll(Arrays.asList(argument.getType(), argument.getCustomSuggestions()));
        }
        for (Object part : parts) {
            if (part == null) {
                continue;
            }
            if (isOf(part, plugin, owner)) {
                return true;
            }
            for (Object held : part.getClass().isHidden() ? memory.values(part) : new Object[0]) {
                if (isOf(held, plugin, owner)) {
                    return true;
                }
            }
        }
        for (CommandNode<?> child : real.getChildren()) {
            if (leadsTo(child, plugin, owner, memory, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOf(Object part, Plugin plugin, Ownership owner) {
        Object command = part instanceof BukkitCommandNode node ? node.getBukkitCommand() : part;
        return owner.owns(command) || command instanceof PluginIdentifiableCommand own && isSame(own.getPlugin(), plugin);
    }

    /** The server reads the commands in other threads to send them, and fails if they change. */
    static void waitForCommandBuilder() {
        if (Commands.COMMAND_SENDING_POOL instanceof ThreadPoolExecutor pool) {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while ((pool.getActiveCount() > 0 || !pool.getQueue().isEmpty()) && System.nanoTime() < end) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
            }
        }
    }

    /** The command behind a node, null when it is one of the game. */
    static Command command(CommandNode<CommandSourceStack> node) {
        return node instanceof BukkitCommandNode classic ? classic.getBukkitCommand() : null;
    }


    static Object permissions() {
        PaperPluginManagerImpl manager = PaperPluginManagerImpl.getInstance();
        return read(PaperPluginManagerImpl.class, "permissionManager", manager);
    }

    private void removePermissions(Set<String> names) {
        names.forEach(manager::removePermission);
        // Paper forgets this second list, and it is the one that gives permissions to operators.
        Object permissions = permissions();
        try {
            Class<?> type = Class.forName("io.papermc.paper.plugin.manager.PaperPermissionManager");
            MethodHandle lists = Memory.lookup().findVirtual(type, "defaultPerms", MethodType.methodType(Map.class));
            for (Object list : ((Map<?, ?>) lists.invoke(permissions)).values()) {
                ((Collection<?>) list).removeIf(item -> names.contains(((Permission) item).getName()));
            }
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
        server.getOnlinePlayers().forEach(Player::recalculatePermissions);
        server.getConsoleSender().recalculatePermissions();
    }

    // Loading

    /** Reads the jar and downloads its libraries. Runs outside the main thread. */
    Prepared prepare(Path file) throws Exception {
        List<PluginProvider<JavaPlugin>> plugins = new ArrayList<>();
        List<PluginProvider<PluginBootstrap>> bootstraps = new ArrayList<>();
        EntrypointHandler collector = new EntrypointHandler() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> void register(Entrypoint<T> entrypoint, PluginProvider<T> provider) {
                if (entrypoint == Entrypoint.BOOTSTRAPPER) {
                    bootstraps.add((PluginProvider<PluginBootstrap>) provider);
                } else {
                    plugins.add((PluginProvider<JavaPlugin>) provider);
                }
            }

            @Override
            public void enter(Entrypoint<?> entrypoint) {
                throw new UnsupportedOperationException();
            }
        };
        FileProviderSource source = new FileProviderSource("File '%s'"::formatted);
        source.registerProviders(collector, source.prepareContext(file));
        if (plugins.isEmpty()) {
            throw new InvalidPluginException("Paper does not want to load it");
        }
        PluginProvider<JavaPlugin> provider = plugins.getFirst();
        try {
            List<String> missing = provider.validateDependencies(manager);
            if (!missing.isEmpty()) {
                throw new InvalidPluginException("it needs " + String.join(", ", missing));
            }
            if (provider instanceof SpigotPluginProvider spigot) {
                downloadLibraries(spigot);
            }
        } catch (Exception e) {
            provider.file().close();
            throw e;
        }
        return new Prepared(provider, bootstraps.isEmpty() ? null : bootstraps.getFirst());
    }

    /** Paper would download them on the main thread; the second time they are already there. */
    private static void downloadLibraries(SpigotPluginProvider provider) throws IOException {
        if (provider.getMeta().getLibraries().isEmpty()) {
            return;
        }
        LibraryLoader loader = (LibraryLoader) read(SpigotPluginProvider.class, "LIBRARY_LOADER", null);
        @SuppressWarnings("unchecked")
        List<Path> paths = (List<Path>) read(SpigotPluginProvider.class, "paperLibraryPaths", provider);
        if (loader.createLoader(provider.getMeta(), paths) instanceof Closeable warm) {
            warm.close();
        }
    }

    /** Creates the plugin without starting it. */
    JavaPlugin create(Prepared prepared) throws Exception {
        PluginProvider<JavaPlugin> provider = prepared.plugin;
        PluginMeta meta = provider.getMeta();
        MetaDependencyTree tree = lists().tree;
        tree.add(meta);
        try {
            applyContext(provider);
            if (prepared.bootstrap != null) {
                applyContext(prepared.bootstrap);
                PluginBootstrap bootstrap = prepared.bootstrap.createInstance();
                PluginBootstrapContextImpl context = PluginBootstrapContextImpl.create(prepared.bootstrap, folder());
                bootstrap.bootstrap(context);
                context.lockLifecycleEventRegistration();
                LaunchEntryPointHandler.INSTANCE.register(Entrypoint.BOOTSTRAPPER, prepared.bootstrap);
            }
            JavaPlugin plugin = provider.createInstance();
            LaunchEntryPointHandler.INSTANCE.register(Entrypoint.PLUGIN, provider);
            manager.loadPlugin(plugin);
            return plugin;
        } catch (Throwable e) {
            tree.remove(meta);
            forgetProvider(Entrypoint.BOOTSTRAPPER, meta);
            forgetLoaders(meta.getName());
            provider.file().close();
            throw e;
        }
    }

    /** Others would look for their classes in the half made plugin, whose jar is closed. */
    private static void forgetLoaders(String name) {
        PaperClassLoaderStorage storage = PaperClassLoaderStorage.instance();
        if (storage instanceof PaperPluginClassLoaderStorage paper) {
            for (ConfiguredPluginClassLoader loader : List.copyOf(paper.getGlobalGroup().getClassLoaders())) {
                if (loader.getConfiguration().getName().equals(name)) {
                    storage.unregisterClassloader(loader);
                }
            }
        }
    }

    private void applyContext(PluginProvider<?> provider) {
        if (provider instanceof DependencyContextHolder holder) {
            holder.setContext(manager);
        }
    }

    void load(Prepared prepared, JavaPlugin plugin) {
        new ServerPluginProviderStorage().processProvided(prepared.plugin, plugin);
    }

    void enable(Plugin plugin) {
        call(CraftServer.class, "enablePlugin", server, Plugin.class, plugin);
        if (!plugin.isEnabled()) {
            return;
        }
        attempt(plugin, "registering its commands", () -> registerCommands(plugin));
        // Many plugins finish their start when the server does, which already happened.
        ServerLoadEvent event = new ServerLoadEvent(ServerLoadEvent.LoadType.RELOAD);
        for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
            if (listener.getPlugin() == plugin) {
                attempt(plugin, "finishing its start", () -> {
                    try {
                        listener.callEvent(event);
                    } catch (org.bukkit.event.EventException e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        }
    }

    void sendCommands() {
        server.syncCommands();
    }

    /** Makes the help of all commands again, as the server only adds what has no entry yet. */
    void refreshHelp() {
        Set<String> indexes = new HashSet<>(Set.of("Aliases", "Bukkit", "Minecraft"));
        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            indexes.add(plugin.getName());
        }
        server.getHelpMap()
                .getHelpTopics()
                .removeIf(topic -> topic.getClass() == GenericCommandHelpTopic.class
                        || topic instanceof CommandAliasHelpTopic
                        || topic.getClass() == IndexHelpTopic.class && indexes.contains(topic.getName()));
        call(server.getHelpMap().getClass(), "initializeCommands", server.getHelpMap(), null, null);
    }

    private static void registerCommands(Plugin plugin) {
        fireCommands(io.papermc.paper.plugin.bootstrap.BootstrapContext.class, plugin.getName());
        fireCommands(Plugin.class, plugin.getName());
    }

    @SuppressWarnings("unchecked")
    private static <O extends LifecycleEventOwner> void fireCommands(Class<O> type, String name) {
        LifecycleEventType<?, ?, ?> commands = LifecycleEvents.COMMANDS;
        PaperCommands.INSTANCE.setValid();
        LifecycleEventRunner.INSTANCE.callEvent(
                (LifecycleEventType<O, ReloadableRegistrarEvent<? super PaperCommands>, ?>) commands,
                new RegistrarEventImpl.ReloadableImpl<>(
                        PaperCommands.INSTANCE, type, ReloadableRegistrarEvent.Cause.RELOAD),
                owner -> type.isInstance(owner) && owner.getPluginMeta().getName().equals(name));
    }

    /** Things a plugin asked for that Paper only does while the server starts. */
    Set<String> startupOnly(Plugin plugin) {
        Set<String> events = new TreeSet<>();
        List<?> types = (List<?>) read(LifecycleEventRunner.class, "lifecycleEventTypes", LifecycleEventRunner.INSTANCE);
        for (Object type : types) {
            if (type != LifecycleEvents.COMMANDS && type instanceof AbstractLifecycleEventType<?, ?, ?> event) {
                collectStartupOnly(event, plugin.getName(), events);
            }
        }
        return events;
    }

    private static <O extends LifecycleEventOwner> void collectStartupOnly(
            AbstractLifecycleEventType<O, ?, ?> type, String name, Set<String> events) {
        // Removing nothing is the only way to look at the handlers without running them.
        type.removeMatching(handler -> {
            if (handler.owner().getPluginMeta().getName().equals(name)) {
                events.add(((LifecycleEventType<?, ?, ?>) type).name());
            }
            return false;
        });
    }

    // Private fields and methods

    private record PaperInstances(List<Plugin> plugins, Map<String, Plugin> names, MetaDependencyTree tree) {}

    @SuppressWarnings("unchecked")
    private PaperInstances lists() {
        Class<?> type = instances.getClass();
        return new PaperInstances(
                (List<Plugin>) read(type, "plugins", instances),
                (Map<String, Plugin>) read(type, "lookupNames", instances),
                (MetaDependencyTree) read(type, "dependencyTree", instances));
    }

    static Object read(Class<?> type, String name, Object target) {
        try {
            Field field = type.getDeclaredField(name);
            MethodHandle getter = Memory.lookup().unreflectGetter(field);
            return target == null ? getter.invoke() : getter.invoke(target);
        } catch (Throwable e) {
            throw new IllegalStateException("This Paper build has no " + type.getSimpleName() + "." + name, e);
        }
    }

    private static void call(Class<?> type, String name, Object target, Class<?> parameter, Object argument) {
        try {
            if (parameter == null) {
                Memory.lookup().findVirtual(type, name, MethodType.methodType(void.class)).invoke(target);
            } else {
                Memory.lookup()
                        .findVirtual(type, name, MethodType.methodType(void.class, parameter))
                        .invoke(target, argument);
            }
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new IllegalStateException("This Paper build has no " + type.getSimpleName() + "." + name, e);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** One failing step must not leave the others undone. */
    private void attempt(Plugin plugin, String what, Runnable step) {
        try {
            step.run();
        } catch (Throwable e) {
            logger.log(Level.SEVERE, plugin.getName() + " failed while " + what, e);
        }
    }

    static File jar(Plugin plugin) {
        return (File) read(JavaPlugin.class, "file", plugin);
    }
}
