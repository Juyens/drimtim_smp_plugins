package dev.drimtim.smpinvsee;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftInventory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Replaces the window of SunLight's /invsee with one laid out like the real inventory.
 * SunLight keeps the command, its permission and the loading and saving of offline players.
 */
public final class SmpInvSeePlugin extends JavaPlugin implements Listener {

    private static final String EDIT_PERMISSION = "drimtim.invsee.edit";

    /** Who is looking (key) at whose inventory (value). */
    private final Map<UUID, Player> open = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        open.keySet().forEach(this::close);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent event) {
        // The class lives in a package per Minecraft version, so only its ends are fixed.
        if (!(event.getInventory() instanceof CraftInventory top)
                || !(top.getInventory() instanceof net.minecraft.world.entity.player.Inventory inventory)
                || !inventory.getClass().getName().matches("su\\.nightexpress\\.sunlight\\..*\\.PlayerInventory")) {
            return;
        }

        event.setCancelled(true);
        Player viewer = (Player) event.getPlayer();
        Player target = (Player) inventory.player.getBukkitEntity();
        Bukkit.getScheduler().runTask(this, () -> show(viewer, target, inventory));
    }

    private void show(Player viewer, Player target, net.minecraft.world.entity.player.Inventory inventory) {
        // The target may have joined or left since the command was used: this inventory would be stale.
        Player online = Bukkit.getPlayer(target.getUniqueId());
        boolean stale = online == null ? ((CraftPlayer) target).getHandle().hasDisconnected() : online != target;
        if (!viewer.isOnline() || stale) {
            return;
        }

        // Moving items inside one's own inventory through two windows could duplicate them.
        boolean editable = viewer.hasPermission(EDIT_PERMISSION) && !viewer.getUniqueId().equals(target.getUniqueId());
        ServerPlayer handle = ((CraftPlayer) viewer).getHandle();
        handle.openMenu(new SimpleMenuProvider(
                (id, own, player) -> new InvSeeMenu(id, own, inventory, editable, () -> open.remove(viewer.getUniqueId())),
                Component.literal(getConfig().getString("title", "").replace("%player%", target.getName()))));
        if (handle.containerMenu instanceof InvSeeMenu) {
            open.put(viewer.getUniqueId(), target);
        }
    }

    // Runs before the server saves the player who leaves.
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        closeViewersOf(event.getPlayer().getName());
    }

    // Edits to an offline player have to be saved before the server loads them.
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) throws Exception {
        String name = event.getName();
        if (open.values().stream().anyMatch(target -> target.getName().equalsIgnoreCase(name))) {
            Bukkit.getScheduler().callSyncMethod(this, () -> {
                closeViewersOf(name);
                return null;
            }).get();
        }
    }

    private void closeViewersOf(String name) {
        open.forEach((viewer, target) -> {
            if (target.getName().equalsIgnoreCase(name)) {
                close(viewer);
            }
        });
    }

    private void close(UUID viewer) {
        Player player = Bukkit.getPlayer(viewer);
        if (player != null) {
            player.closeInventory();
        }
        open.remove(viewer);
    }
}
