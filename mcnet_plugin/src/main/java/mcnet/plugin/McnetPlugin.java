package mcnet.plugin;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Updates the server from its mcnet network, on request and when the server stops. */
public final class McnetPlugin extends JavaPlugin {
    private static final String PERMISSION = "mcnet.update";
    // The watchdog can kill a server that takes a minute to stop.
    private static final Duration STOP_LIMIT = Duration.ofSeconds(40);

    private final ReentrantLock updating = new ReentrantLock();
    private Updater updater;

    @Override
    public void onEnable() {
        if (LauncherClient.isPresent()) {
            registerCommand("mcnet", "Updates the server from its mcnet network", new LauncherCommand());
            new LauncherEvents(this).listen();
            return;
        }
        saveDefaultConfig();
        updater = new Updater(
                Path.of(""), getDataPath(), Bukkit.getUpdateFolderFile().toPath());
        registerCommand("mcnet", "Updates the server from its mcnet network", new McnetCommand());
        if (!settings().isConfigured()) {
            getLogger().warning("Set repo and server in plugins/Mcnet/config.yml to receive updates");
        }
    }

    @Override
    public void onDisable() {
        if (updater == null || !Bukkit.isStopping()) {
            return;
        }
        Settings settings = settings();
        if (settings.isConfigured() && getConfig().getBoolean("update-on-stop")) {
            updateBeforeStop(settings);
        }
        // An update that is still running has not finished its staged files.
        if (startUpdating(Duration.ofSeconds(10))) {
            try {
                updater.applyServerFiles();
            } catch (IOException e) {
                getLogger().log(Level.SEVERE, "Could not replace the server files", e);
            } finally {
                updating.unlock();
            }
        }
    }

    private void updateBeforeStop(Settings settings) {
        Thread thread = Thread.ofPlatform()
                .name("mcnet-update")
                .daemon()
                .start(() -> update(settings, getLogger()::info, STOP_LIMIT));
        try {
            if (!thread.join(STOP_LIMIT)) {
                getLogger().warning("The update took too long, it will be tried again on the next stop");
                thread.interrupt();
                thread.join(Duration.ofSeconds(5));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Settings settings() {
        return new Settings(
                getConfig().getString("repo", ""),
                getConfig().getString("ref", "main"),
                getConfig().getString("server", ""));
    }

    private boolean startUpdating(Duration limit) {
        try {
            return updating.tryLock(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void update(Settings settings, Consumer<String> output, Duration limit) {
        if (!startUpdating(limit)) {
            output.accept("An update is already running");
            return;
        }
        try {
            output.accept("Looking for changes in " + settings.repo());
            report(updater.update(settings), output);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            output.accept("Update failed: " + e.getMessage());
        } finally {
            updating.unlock();
        }
    }

    private static void report(Updater.Result result, Consumer<String> output) {
        if (result.hasChanges()) {
            output.accept("Ready for the next start: " + result.jars().size() + " plugins and "
                    + result.files().size() + " files");
            result.jars().forEach(jar -> output.accept("  " + jar));
            result.files().forEach(file -> output.accept("  " + file));
        } else {
            output.accept("No new changes");
        }
        if (!result.newRuntime().isEmpty()) {
            output.accept("The network asks for " + result.newRuntime() + ", change it in the panel of the host");
        }
    }

    /** The launcher does the work, and the plugin only passes the command on. */
    private final class LauncherCommand implements BasicCommand {
        private static final List<String> COMMANDS = List.of("status", "update");

        @Override
        public void execute(CommandSourceStack source, String[] args) {
            CommandSender sender = source.getSender();
            if (args.length != 1 || !COMMANDS.contains(args[0])) {
                sender.sendMessage(Component.text("Usage: /mcnet <status|update>", NamedTextColor.RED));
                return;
            }
            Thread.ofPlatform().name("mcnet-launcher").daemon().start(() -> send(args[0], sender));
        }

        private void send(String command, CommandSender sender) {
            try {
                LauncherClient.send(
                        command, line -> sender.sendMessage(Component.text(line, NamedTextColor.GRAY)));
            } catch (IOException e) {
                sender.sendMessage(Component.text("The launcher does not answer", NamedTextColor.RED));
                getLogger().log(Level.WARNING, "Could not send " + command + " to the launcher", e);
            }
        }

        @Override
        public Collection<String> suggest(CommandSourceStack source, String[] args) {
            return args.length <= 1 ? COMMANDS : List.of();
        }

        @Override
        public String permission() {
            return PERMISSION;
        }
    }

    private final class McnetCommand implements BasicCommand {
        @Override
        public void execute(CommandSourceStack source, String[] args) {
            CommandSender sender = source.getSender();
            if (args.length != 1 || !args[0].equals("update")) {
                sender.sendPlainMessage("Usage: /mcnet update");
                return;
            }
            reloadConfig();
            Settings settings = settings();
            if (!settings.isConfigured()) {
                sender.sendPlainMessage("Set repo and server in plugins/Mcnet/config.yml first");
                return;
            }
            Thread.ofPlatform().name("mcnet-update").daemon().start(() -> update(settings, sender::sendPlainMessage, Duration.ZERO));
        }

        @Override
        public Collection<String> suggest(CommandSourceStack source, String[] args) {
            return args.length <= 1 ? List.of("update") : List.of();
        }

        @Override
        public String permission() {
            return PERMISSION;
        }
    }
}
