package dev.drimtim.smppack;

import java.time.Duration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

/** Entry point. */
public final class SmpPackPlugin extends JavaPlugin {

    private @Nullable PackExpansion expansion;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        PackTracker tracker = new PackTracker();
        getServer().getPluginManager().registerEvents(new PackListener(tracker, getConfig()), this);
        Duration max = Duration.ofSeconds(Math.max(0, getConfig().getLong("join-protection.max-seconds")));
        getServer().getPluginManager()
                .registerEvents(new ProtectionListener(new JoinProtection(max, System::nanoTime)), this);
        expansion = new PackExpansion(tracker, getPluginMeta().getVersion());
        expansion.register();
    }

    @Override
    public void onDisable() {
        if (expansion != null) {
            expansion.unregister();
        }
    }
}
