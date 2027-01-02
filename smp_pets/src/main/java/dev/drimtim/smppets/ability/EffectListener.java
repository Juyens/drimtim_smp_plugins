package dev.drimtim.smppets.ability;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Keeps what effects create within limits. */
public final class EffectListener implements Listener {

    private final EffectTools tools;

    public EffectListener(EffectTools tools) {
        this.tools = tools;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onExplode(EntityExplodeEvent event) {
        if (tools.isHarmless(event.getEntity())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (tools.isHeldStill(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHelperTarget(EntityTargetEvent event) {
        if (event.getTarget() != null && (tools.isHelperOf(event.getEntity(), event.getTarget())
                || tools.isHelper(event.getEntity()) && tools.isHelper(event.getTarget()))) {
            event.setCancelled(true);
        }
    }

    /** What the owner attacks, the helpers attack too. Nothing they do can hurt the owner. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHelperDamage(EntityDamageByEntityEvent event) {
        if (tools.isHelperOf(event.getDamager(), event.getEntity())
                || event.getDamager() instanceof Player && tools.isHelperOf(event.getEntity(), event.getDamager())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onHelperDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (tools.isHelper(entity)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    /** They would give a block that was never there. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (tools.isTemporary(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        tools.forget(event.getPlayer());
    }
}
