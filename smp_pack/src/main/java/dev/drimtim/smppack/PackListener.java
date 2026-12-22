package dev.drimtim.smppack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Feeds the tracker with what each client reports and explains how to get the pack. */
final class PackListener implements Listener {

    private final PackTracker tracker;
    private final List<String> declinedMessage;
    private final List<String> failedMessage;
    private final Set<UUID> notified = new HashSet<>();

    PackListener(PackTracker tracker, FileConfiguration config) {
        this.tracker = tracker;
        this.declinedMessage = config.getStringList("messages.declined");
        this.failedMessage = config.getStringList("messages.failed");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onStatus(PlayerResourcePackStatusEvent event) {
        Player player = event.getPlayer();
        UUID pack = event.getID();
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> tracker.loaded(player.getUniqueId(), pack);
            case DISCARDED -> tracker.unloaded(player.getUniqueId(), pack);
            case DECLINED -> {
                tracker.unloaded(player.getUniqueId(), pack);
                notifyOnce(player, declinedMessage);
            }
            case FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL -> {
                tracker.unloaded(player.getUniqueId(), pack);
                notifyOnce(player, failedMessage);
            }
            // Still on its way: whatever was loaded before stays in use.
            case ACCEPTED, DOWNLOADED -> { }
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        tracker.forget(player);
        notified.remove(player);
    }

    private void notifyOnce(Player player, List<String> message) {
        if (!message.isEmpty() && notified.add(player.getUniqueId())) {
            message.forEach(line -> player.sendMessage(MiniMessage.miniMessage().deserialize(line)));
        }
    }
}
