package dev.drimtim.smpinvites.access;

import dev.drimtim.smpinvites.config.Configuration;
import dev.drimtim.smpinvites.config.MessageKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

/**
 * Turns everyone away. Used when the plugin can't open its database, because without it
 * the server would silently be open to anyone.
 */
public final class LockdownListener implements Listener {

    private final Configuration configuration;

    public LockdownListener(Configuration configuration) {
        this.configuration = configuration;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        event.disallow(
                AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                configuration.messages().get(MessageKey.KICK_STORAGE));
    }
}
