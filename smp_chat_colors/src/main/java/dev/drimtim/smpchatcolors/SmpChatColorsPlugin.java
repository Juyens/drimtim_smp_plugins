package dev.drimtim.smpchatcolors;

import org.bukkit.plugin.java.JavaPlugin;

/** Entry point. */
public final class SmpChatColorsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(new ChatListener(), this);
    }
}
