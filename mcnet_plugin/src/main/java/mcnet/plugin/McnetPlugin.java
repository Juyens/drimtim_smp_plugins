package mcnet.plugin;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Brings the commands and the restart countdown of mcnet-launcher into the game. */
public final class McnetPlugin extends JavaPlugin {
    private static final String PERMISSION = "mcnet.update";

    @Override
    public void onEnable() {
        if (!LauncherClient.isPresent()) {
            getLogger().info("mcnet-launcher did not start this server, so there is nothing to do");
            return;
        }
        registerCommand("mcnet", "Updates the server from its mcnet network", new LauncherCommand());
        new LauncherEvents(this).listen();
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
}
