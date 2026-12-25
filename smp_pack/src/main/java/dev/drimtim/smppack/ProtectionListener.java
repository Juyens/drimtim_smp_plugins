package dev.drimtim.smppack;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.jspecify.annotations.Nullable;

/** Keeps players safe while their game is frozen loading the pack. */
final class ProtectionListener implements Listener {

    private final JoinProtection protection;

    ProtectionListener(JoinProtection protection) {
        this.protection = protection;
    }

    /** Runs first, so the protection is there before any plugin sends the pack. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        protection.start(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onStatus(PlayerResourcePackStatusEvent event) {
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED, DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL ->
                    protection.end(event.getPlayer().getUniqueId());
            // Still on its way, or an old pack leaving.
            case ACCEPTED, DOWNLOADED, DISCARDED -> { }
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        protection.end(event.getPlayer().getUniqueId());
    }

    /** Protected players neither take damage nor deal it, so it is no use for fighting. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        boolean canBeStopped = event.getCause() != DamageCause.VOID && event.getCause() != DamageCause.KILL;
        if (canBeStopped && isProtected(event.getEntity())
                || isProtected(event.getDamageSource().getCausingEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onTarget(EntityTargetLivingEntityEvent event) {
        if (isProtected(event.getTarget())) {
            event.setCancelled(true);
        }
    }

    private boolean isProtected(@Nullable Entity entity) {
        return entity instanceof Player player && protection.isProtected(player.getUniqueId());
    }
}
