package dev.drimtim.smptags;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executor;
import net.luckperms.api.LuckPerms;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.java.JavaPlugin;

/** Entry point: builds the pieces and connects them to the server. */
public final class SmpTagsPlugin extends JavaPlugin {

    /** Comes before CustomNameplates is enabled, which is when it reads its images. */
    @Override
    public void onLoad() {
        Decorations.install(this, nameplatesFolder());
    }

    @Override
    public void onEnable() {
        Configuration configuration = new Configuration(this);
        configuration.reload();

        LuckPerms luckPerms = getServer().getServicesManager().load(LuckPerms.class);
        Economy economy = getServer().getServicesManager().load(Economy.class);
        if (luckPerms == null || economy == null) {
            getSLF4JLogger().error("{} is not available, so the tags menu is off",
                    luckPerms == null ? "LuckPerms" : "An economy plugin for Vault");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        Executor mainThread = getServer().getScheduler().getMainThreadExecutor(this);
        Nameplates nameplates = new Nameplates(nameplatesFolder(), getSLF4JLogger());
        Permissions permissions = new Permissions(luckPerms);
        Shop shop = new Shop(economy, permissions, mainThread, getSLF4JLogger());
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new TagPlaceholder(nameplates, configuration, getPluginMeta().getVersion()).register();
        }
        TagsMenu menu = new TagsMenu(configuration, nameplates, permissions, shop, mainThread, getSLF4JLogger());
        TagsCommand command = new TagsCommand(configuration, menu);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "Preview, buy and equip tags", List.of()));
    }

    private Path nameplatesFolder() {
        return getDataPath().resolveSibling("CustomNameplates");
    }
}
