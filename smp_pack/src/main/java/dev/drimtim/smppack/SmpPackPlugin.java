package dev.drimtim.smppack;

import java.util.concurrent.TimeUnit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/** Entry point. */
public final class SmpPackPlugin extends JavaPlugin {

    private volatile @Nullable Settings settings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        load();
        PackGate gate = new PackGate(this);
        getServer().getPluginManager().registerEvents(gate, this);
        getServer().getAsyncScheduler().runAtFixedRate(this, _ -> gate.followBuild(), 0, 1, TimeUnit.SECONDS);
    }

    /** {@code /smppack reload}: the next player to join already gets the new texts. */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            return false;
        }
        reloadConfig();
        load();
        sender.sendPlainMessage("SMPPack: config.yml reloaded.");
        return true;
    }

    Settings settings() {
        Settings current = settings;
        if (current == null) {
            throw new IllegalStateException("The plugin is not enabled");
        }
        return current;
    }

    private void load() {
        settings = Settings.read(getConfig(), getDataFolder().toPath().resolveSibling(""));
    }
}
