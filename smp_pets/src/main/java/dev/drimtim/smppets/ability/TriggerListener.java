package dev.drimtim.smppets.ability;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import dev.drimtim.smppets.pet.PetBodies;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jspecify.annotations.Nullable;

/**
 * Turns game events into triggers. It goes last and skips cancelled events, so whatever a
 * protection plugin blocks doesn't set off abilities either.
 */
public final class TriggerListener implements Listener {

    private final AbilityEngine engine;
    private final PetBodies bodies;

    public TriggerListener(AbilityEngine engine, PetBodies bodies) {
        this.engine = engine;
        this.bodies = bodies;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity victim)
                || victim instanceof ArmorStand || bodies.isPet(victim)) {
            return;
        }
        boolean projectile = event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Projectile;
        LivingEntity attacker = attacker(event);

        if (attacker instanceof Player player && !player.equals(victim)) {
            Trigger trigger = victim instanceof Player
                    ? projectile ? Trigger.SHOOT_PLAYER : Trigger.ATTACK_PLAYER
                    : projectile ? Trigger.SHOOT_MOB : Trigger.ATTACK_MOB;
            engine.fire(trigger, player, victim, event);
        }
        if (victim instanceof Player player && !event.isCancelled()) {
            defend(player, attacker, projectile, event);
        }
    }

    private void defend(
            Player player, @Nullable LivingEntity attacker, boolean projectile, EntityDamageEvent event) {
        if (projectile) {
            engine.fire(Trigger.DEFEND_PROJECTILE, player, attacker, event);
        }
        if (attacker != null && !attacker.equals(player)) {
            engine.fire(attacker instanceof Player ? Trigger.DEFEND_PLAYER : Trigger.DEFEND_MOB,
                    player, attacker, event);
        } else if (!projectile) {
            engine.fire(environment(event.getCause()), player, null, event);
        }
    }

    private static Trigger environment(EntityDamageEvent.DamageCause cause) {
        return switch (cause) {
            case FALL, FLY_INTO_WALL -> Trigger.FALL_DAMAGE;
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> Trigger.FIRE_DAMAGE;
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> Trigger.EXPLOSION_DAMAGE;
            case DROWNING -> Trigger.DROWN_DAMAGE;
            default -> Trigger.OTHER_DAMAGE;
        };
    }

    private static @Nullable LivingEntity attacker(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent hit)) {
            return null;
        }
        if (hit.getDamager() instanceof Projectile projectile) {
            return projectile.getShooter() instanceof LivingEntity shooter ? shooter : null;
        }
        return hit.getDamager() instanceof LivingEntity living ? living : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim) && !bodies.isPet(victim)) {
            engine.fire(victim instanceof Player ? Trigger.KILL_PLAYER : Trigger.KILL_MOB, killer, victim, null);
        }
        if (event instanceof PlayerDeathEvent death) {
            engine.fire(Trigger.DEATH, death.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent event) {
        engine.fire(Trigger.MINE, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (event.getItem().getType().isEdible()) {
            engine.fire(Trigger.EAT, event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            engine.fire(Trigger.FISH, event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        engine.fire(Trigger.JUMP, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking()) {
            engine.fire(Trigger.SNEAK, event.getPlayer());
        }
    }

    /** Clicking the air arrives already cancelled, so this one looks at the action instead. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && event.getHand() == EquipmentSlot.HAND) {
            engine.fire(Trigger.RIGHT_CLICK, event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player) {
            engine.fire(Trigger.SHOOT_BOW, player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemBreak(PlayerItemBreakEvent event) {
        engine.fire(Trigger.ITEM_BREAK, event.getPlayer());
    }
}
