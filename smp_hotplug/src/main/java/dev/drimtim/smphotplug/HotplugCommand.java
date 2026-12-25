package dev.drimtim.smphotplug;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.configuration.PluginMeta;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;

/** The /hotplug command. */
final class HotplugCommand {

    private static final String ALL = "all";

    private interface Action {
        void run(CommandSender sender, String argument) throws Exception;
    }

    private final Hotplug hotplug;
    private final Executor worker;
    private final Set<String> untouchable;
    private final Logger logger;
    private final AtomicBoolean busy = new AtomicBoolean();

    HotplugCommand(Hotplug hotplug, Executor worker, Set<String> untouchable, Logger logger) {
        this.hotplug = hotplug;
        this.worker = worker;
        this.untouchable = untouchable;
        this.logger = logger;
    }

    LiteralCommandNode<CommandSourceStack> node() {
        SuggestionProvider<CommandSourceStack> loaded = suggest(() -> Arrays.stream(
                        Bukkit.getPluginManager().getPlugins())
                .map(Plugin::getName)
                .filter(name -> !untouchable.contains(name.toLowerCase(Locale.ROOT)))
                .toList());
        return Commands.literal("hotplug")
                .requires(source -> source.getSender().hasPermission("smphotplug.admin"))
                .then(Commands.literal("load")
                        .then(Commands.argument("jars", StringArgumentType.greedyString())
                                .suggests(suggest(HotplugCommand::newJars))
                                .executes(context -> start(context, "jars", this::load))))
                .then(Commands.literal("unload")
                        .then(Commands.argument("plugin", StringArgumentType.word())
                                .suggests(loaded)
                                .executes(context -> start(context, "plugin", (s, p) -> unload(s, p, false)))
                                .then(Commands.literal(ALL)
                                        .executes(context ->
                                                start(context, "plugin", (s, p) -> unload(s, p, true))))))
                .then(Commands.literal("reload")
                        .then(Commands.argument("plugin", StringArgumentType.word())
                                .suggests(loaded)
                                .executes(context -> start(context, "plugin", this::reload))
                                .then(Commands.literal(ALL)
                                        .executes(context -> start(context, "plugin", this::reloadWithNeeds)))))
                .then(Commands.literal("check").executes(context -> start(context, null, (s, p) -> check(s))))
                .build();
    }

    private static SuggestionProvider<CommandSourceStack> suggest(Supplier<List<String>> options) {
        return (context, builder) -> {
            String typed = builder.getRemainingLowerCase();
            options.get().stream()
                    .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed))
                    .forEach(builder::suggest);
            return builder.buildFuture();
        };
    }

    /**
     * Tries once more those that did not start, with the plugins they call optional: some cannot
     * do without them after all, and when the server starts they would be there.
     */
    private Hotplug.Started withOptional(CommandSender sender, Map<String, Path> files, Hotplug.Started first)
            throws Exception {
        Map<String, Path> failed = new LinkedHashMap<>(files);
        failed.keySet().retainAll(first.failed().keySet());
        Map<String, Path> optional = failed.isEmpty() ? Map.of() : hotplug.optionalFor(failed);
        if (optional.isEmpty()) {
            return first;
        }
        send(
                sender,
                "<white><names></white> did not start alone. Trying again with what it can use: "
                        + "<white><optional></white>.",
                "names",
                String.join(", ", failed.keySet()),
                "optional",
                String.join(", ", optional.keySet()));
        Map<String, Path> together = new LinkedHashMap<>(optional);
        together.putAll(failed);
        Hotplug.Started second = hotplug.load(together);
        List<String> brought = new ArrayList<>(second.loaded());
        brought.retainAll(optional.keySet());
        if (!brought.isEmpty() && second.failed().keySet().containsAll(failed.keySet())) {
            // They were not the reason, and nobody asked for them.
            hotplug.unload(brought.reversed());
            second.loaded().removeAll(brought);
        }
        List<String> loaded = new ArrayList<>(first.loaded());
        loaded.addAll(second.loaded());
        Map<String, String> reasons = new LinkedHashMap<>(second.failed());
        reasons.keySet().retainAll(files.keySet());
        Set<String> startupOnly = new TreeSet<>(first.startupOnly());
        startupOnly.addAll(second.startupOnly());
        return new Hotplug.Started(loaded, reasons, startupOnly);
    }

    private static List<String> newJars() {
        Set<Path> used = new TreeSet<>();
        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            used.add(ServerPlugins.jar(plugin).toPath().getFileName());
        }
        try (var files = Files.list(ServerPlugins.folder())) {
            return files.map(Path::getFileName)
                    .filter(file -> file.toString().endsWith(".jar") && !used.contains(file))
                    .map(Path::toString)
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private int start(CommandContext<CommandSourceStack> context, String argument, Action action) {
        CommandSender sender = context.getSource().getSender();
        String value = argument == null ? null : StringArgumentType.getString(context, argument);
        if (!busy.compareAndSet(false, true)) {
            send(sender, "<yellow>There is another plugin change in progress.");
            return 0;
        }
        worker.execute(() -> {
            hotplug.begin();
            try {
                action.run(sender, value);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (InvalidPluginException e) {
                logger.log(Level.WARNING, "Could not change a plugin", e);
                send(sender, "<red>It could not be done: <white><reason></white>.", "reason", Hotplug.reason(e));
            } catch (Exception | LinkageError e) {
                logger.log(Level.SEVERE, "Could not change a plugin", e);
                send(sender, "<red>It could not be done: <white><reason></white>.", "reason", Hotplug.reason(e));
            } finally {
                busy.set(false);
            }
        });
        return 1;
    }

    private void load(CommandSender sender, String jars) throws Exception {
        Map<String, Path> files = new LinkedHashMap<>();
        for (String jar : jars.split(",")) {
            Path file = file(jar.strip());
            PluginMeta meta = ServerPlugins.meta(file);
            if (meta == null) {
                throw new InvalidPluginException(file.getFileName() + " is not a plugin");
            }
            files.put(meta.getName(), file);
        }
        Map<String, Path> missing = hotplug.missingFor(files);
        if (!missing.isEmpty()) {
            send(sender, "Loading what it needs too: <white><names></white>.", "names", String.join(", ", missing.keySet()));
            files.putAll(missing);
        }
        explain(sender, "Running", withOptional(sender, files, hotplug.load(files)));
    }

    /** Only what is in the folder, so the command cannot reach the rest of the disk. */
    private static Path file(String jar) throws IOException, InvalidPluginException {
        String name = jar.endsWith(".jar") ? jar : jar + ".jar";
        try (var files = Files.list(ServerPlugins.folder())) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().equalsIgnoreCase(name))
                    .findFirst()
                    .orElseThrow(() -> new InvalidPluginException("there is no " + name + " in the plugins folder"));
        }
    }

    private void unload(CommandSender sender, String plugin, boolean all) throws Exception {
        List<String> names = changeable(plugin);
        if (names.size() > 1 && !all) {
            send(
                    sender,
                    "<yellow>These plugins need it: <white><names></white>. To remove them too, use "
                            + "<white>/hotplug unload <plugin> all</white>.",
                    "names",
                    String.join(", ", names.subList(0, names.size() - 1)),
                    "plugin",
                    plugin);
            return;
        }
        List<String> worlds = hotplug.worldsOf(names);
        if (!worlds.isEmpty() && !all) {
            send(
                    sender,
                    "<yellow>In use: it makes the terrain of the world <white><worlds></white>. To remove it anyway, use "
                            + "<white>/hotplug unload <plugin> all</white>, and later <white>/hotplug check</white> "
                            + "closes that world when it is empty.",
                    "worlds",
                    String.join(", ", worlds),
                    "plugin",
                    plugin);
            return;
        }
        Report report = hotplug.unload(names);
        send(sender, "<green>Removed: <white><names></white>.</green>" + pause(), "names", String.join(", ", names));
        explain(sender, report);
    }

    private void reload(CommandSender sender, String plugin) throws Exception {
        List<String> names = changeable(plugin);
        if (names.size() > 1) {
            send(
                    sender,
                    "These plugins use it and are reloaded too: <white><names></white>.",
                    "names",
                    String.join(", ", names.subList(0, names.size() - 1)));
        }
        Hotplug.Reloaded result = hotplug.reload(names);
        explain(sender, "Reloaded", result.started());
        explain(sender, result.report());
    }

    private void reloadWithNeeds(CommandSender sender, String plugin) throws Exception {
        if (ServerPlugins.jars().get(plugin) == null) {
            throw new InvalidPluginException("there is no jar of " + plugin + " in the plugins folder");
        }
        List<String> names = allowed(hotplug.withNeeds(plugin));
        send(sender, "Restarting together: <white><names></white>.", "names", String.join(", ", names));
        Hotplug.Reloaded result = hotplug.reloadWithNeeds(plugin, names);
        explain(sender, "Reloaded", result.started());
        explain(sender, result.report());
    }

    private void explainKeepers(CommandSender sender, Set<String> keepers) {
        for (String keeper : keepers) {
            warn(
                    sender,
                    "- The plugin <white><keeper></white> still remembers what was removed. Reload it to let go of it: "
                            + "<white>/hotplug reload <keeper></white>.",
                    "keeper",
                    keeper);
        }
    }

    /** Tries to let go of what is left, and says of the rest why it stays and what to do about it. */
    private void check(CommandSender sender) throws Exception {
        if (hotplug.removed().isEmpty()) {
            send(sender, "No plugin was removed since the server started.");
            return;
        }
        Hotplug.Remaining still = hotplug.retry();
        for (String world : still.closed()) {
            send(
                    sender,
                    "Saved and closed the world <white><world></white>, which was empty and needed a removed plugin. "
                            + "Its files are still there.",
                    "world",
                    world);
        }
        if (still.plugins().isEmpty()) {
            send(sender, "<green>Everything that was removed is gone from memory.");
            return;
        }
        warn(
                sender,
                "<yellow>Still in memory: <white><names></white>. They are off, but this keeps them:",
                "names",
                String.join(", ", still.plugins()));
        still.worlds()
                .forEach((world, reason) -> warn(
                        sender,
                        "- The world <white><world></white> needs them for its terrain, and <reason>.",
                        "world",
                        world,
                        "reason",
                        reason));
        explainKeepers(sender, still.keepers());
        if (!still.threads().isEmpty()) {
            warn(
                    sender,
                    "- They are still working on something and do not stop: <white><threads></white>. Only a restart ends it.",
                    "threads",
                    String.join(", ", still.threads()));
        }
        still.holders().forEach(holder -> logger.warning("Still used by: " + holder));
        if (still.worlds().isEmpty() && still.keepers().isEmpty() && still.threads().isEmpty()) {
            explainUnknown(sender, still);
        }
    }

    private void explainUnknown(CommandSender sender, Hotplug.Remaining still) {
        if (!still.holders().isEmpty()) {
            warn(
                    sender,
                    "- The server itself still points to them, and it is not safe to change that part while it runs. "
                            + "The console says which. A restart frees them.");
        } else if (still.isSure()) {
            warn(sender, "- Nothing that can be seen. They only take memory, until the next restart.");
        } else {
            warn(sender, "- Unknown: there was not enough free memory to look everywhere. A restart frees them.");
        }
    }

    private List<String> changeable(String plugin) throws Exception {
        return allowed(hotplug.withDependents(plugin));
    }

    private List<String> allowed(List<String> names) throws InvalidPluginException {
        List<String> blocked = new ArrayList<>(names);
        blocked.removeIf(name -> !untouchable.contains(name.toLowerCase(Locale.ROOT)));
        if (!blocked.isEmpty()) {
            throw new InvalidPluginException(String.join(", ", blocked) + " is protected");
        }
        return names;
    }

    private void explain(CommandSender sender, String what, Hotplug.Started started) throws Exception {
        if (!started.loaded().isEmpty()) {
            send(
                    sender,
                    "<green><what>: <white><names></white>.</green>" + pause(),
                    "what",
                    what,
                    "names",
                    String.join(", ", started.loaded()));
        }
        started.failed()
                .forEach((name, reason) -> send(
                        sender,
                        "<red><name> is not running: <white><reason></white>.",
                        "name",
                        name,
                        "reason",
                        reason));
        for (String name : started.failed().keySet()) {
            List<String> needs = hotplug.needs(name);
            if (!needs.isEmpty()) {
                send(
                        sender,
                        "<yellow><name> may have to start together with <white><needs></white>. To restart them all, "
                                + "use <white>/hotplug reload <name> all</white>.",
                        "name",
                        name,
                        "needs",
                        String.join(", ", needs));
            }
        }
        if (!started.startupOnly().isEmpty()) {
            send(
                    sender,
                    "<yellow>Part of it only works after a restart: <white><events></white>.",
                    "events",
                    String.join(", ", started.startupOnly()));
        }
    }

    private void explain(CommandSender sender, Report report) {
        report.actions().forEach((what, times) -> logger.info("Cleaned: " + what + " x" + times));
        if (!report.threads().forced().isEmpty()) {
            warn(
                    sender,
                    "<yellow>These threads did not want to stop and were ended by force: <white><names></white>. "
                            + "Check that the plugin's data is fine.",
                    "names",
                    String.join(", ", report.threads().forced()));
        }
        if (!report.threads().alive().isEmpty()) {
            warn(
                    sender,
                    "<red>These threads are still running: <white><names></white>. Restart the server.",
                    "names",
                    String.join(", ", report.threads().alive()));
        }
        if (!report.worlds().isEmpty()) {
            warn(
                    sender,
                    "<yellow>The world <white><worlds></white> still needs it for its terrain. When it is empty, "
                            + "<white>/hotplug check</white> closes it and lets go of the rest.",
                    "worlds",
                    String.join(", ", report.worlds()));
        }
        if (!report.left().isEmpty()) {
            report.left().forEach(what -> logger.warning("Still used by: " + what));
            if (report.keepers().isEmpty()) {
                warn(sender, "<yellow>Something of it is still in use. Use <white>/hotplug check</white> to try again and see why.");
            }
            explainKeepers(sender, report.keepers());
        }
    }

    private String pause() {
        return " The longest pause was " + hotplug.longestPause() + " ms.";
    }

    /** Something is still to be done, so it stays in the log too and not only in the chat of a player. */
    private void warn(CommandSender sender, String message, String... values) {
        if (!(sender instanceof ConsoleCommandSender)) {
            send(sender, message, values);
        }
        logger.warning(PlainTextComponentSerializer.plainText().serialize(text(message, values)));
    }

    private void send(CommandSender sender, String message, String... values) {
        sender.sendMessage(text(message, values));
    }

    private static Component text(String message, String... values) {
        var builder = TagResolver.builder();
        for (int i = 0; i < values.length; i += 2) {
            builder.resolver(Placeholder.unparsed(values[i], values[i + 1]));
        }
        return MiniMessage.miniMessage().deserialize("<gray>" + message, builder.build());
    }
}
