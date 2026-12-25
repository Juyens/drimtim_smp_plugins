package dev.drimtim.smpchatcolors;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** Colors the message after it was cleaned and before the chat plugin formats it. */
final class ChatListener implements Listener {

    private static final String PERMISSION = "smpchatcolors.use";

    /**
     * Starts from the signed message, the only one that keeps what the player typed: the others
     * have already lost their colors by now. Messages without colors are left as they are.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        if (!event.getPlayer().hasPermission(PERMISSION)) {
            return;
        }
        ChatColors.parse(event.signedMessage().message()).ifPresent(event::message);
    }
}
