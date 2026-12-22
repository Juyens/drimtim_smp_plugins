package dev.drimtim.smppack;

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
