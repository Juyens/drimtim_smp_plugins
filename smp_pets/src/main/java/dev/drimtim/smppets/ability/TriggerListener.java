package dev.drimtim.smppets.ability;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import dev.drimtim.smppets.pet.ActivePet;
import dev.drimtim.smppets.pet.ActivePets;
import dev.drimtim.smppets.pet.PetBodies;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jspecify.annotations.Nullable;

/**
 * Turns game events into triggers. It goes last and skips cancelled events, so whatever a
 * protection plugin blocks doesn't set off abilities either.
 */
public final class TriggerListener implements Listener {

    private final ActivePets pets;
    private final AbilityEngine engine;
    private final PetBodies bodies;

    public TriggerListener(ActivePets pets, PetBodies bodies) {
        this.pets = pets;
        this.engine = pets.abilities();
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
            ActivePet pet = pets.of(player);
            if (pet != null) {
                pet.addHit();
            }
            engine.fire(trigger, player, victim, event);
        }
        if (victim instanceof Player player && !event.isCancelled()) {
            ActivePet pet = pets.of(player);
            if (pet != null) {
                pet.endCombo();
            }
            defend(player, attacker, projectile, event);
        }
    }

    private void defend(
            Player player, @Nullable LivingEntity attacker, boolean projectile, EntityDamageEvent event) {
        if (player.isBlocking() && event.getFinalDamage() == 0) {
            engine.fire(Trigger.BLOCK_WITH_SHIELD, player, attacker, event);
            return;
        }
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
            case LIGHTNING -> Trigger.LIGHTNING_DAMAGE;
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

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim) && !bodies.isPet(victim)) {
            engine.fire(victim instanceof Player ? Trigger.KILL_PLAYER : Trigger.KILL_MOB, killer, victim, event);
        }
        if (event instanceof PlayerDeathEvent death) {
            engine.fire(Trigger.DEATH, death.getEntity(), null, death);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMine(BlockBreakEvent event) {
        engine.fire(Trigger.MINE, event.getPlayer(), null, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDrops(BlockDropItemEvent event) {
        engine.fire(Trigger.BLOCK_DROPS, event.getPlayer(), null, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (event.getItem().getType().isEdible()) {
            engine.fire(Trigger.EAT, event.getPlayer(), null, event);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        switch (event.getState()) {
            case CAUGHT_FISH -> engine.fire(Trigger.FISH, player, null, event);
            case FISHING -> engine.fire(Trigger.FISH_CAST, player, null, event);
            case BITE -> engine.fire(Trigger.FISH_BITE, player, null, event);
            case CAUGHT_ENTITY -> {
                if (event.getCaught() instanceof LivingEntity caught && !bodies.isPet(caught)) {
                    engine.fire(Trigger.HOOK_ENTITY, player, caught, event);
                }
            }
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        engine.fire(Trigger.JUMP, event.getPlayer(), null, event);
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
            if (event.getMaterial() == Material.GOAT_HORN && !event.getPlayer().hasCooldown(Material.GOAT_HORN)) {
                engine.fire(Trigger.PLAY_HORN, event.getPlayer());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClickEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && event.getRightClicked() instanceof LivingEntity clicked) {
            engine.fire(Trigger.RIGHT_CLICK_ENTITY, event.getPlayer(), clicked, event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerArmSwingEvent event) {
        if (event.getHand() == EquipmentSlot.HAND) {
            engine.fire(Trigger.SWING, event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHold(PlayerItemHeldEvent event) {
        engine.fire(Trigger.HOLD_ITEM, event.getPlayer(), null, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player) {
            engine.fire(Trigger.SHOOT_BOW, player, null, event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLand(ProjectileHitEvent event) {
        if (event.getHitBlock() != null && event.getEntity() instanceof AbstractArrow arrow
                && arrow.getShooter() instanceof Player player) {
            engine.fire(Trigger.ARROW_LAND, player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && event.getEntity() instanceof Player player) {
            engine.fire(Trigger.GLIDE, player, null, event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemBreak(PlayerItemBreakEvent event) {
        engine.fire(Trigger.ITEM_BREAK, event.getPlayer());
    }

    /** Only when they change blocks, since this event comes many times per second. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWalk(PlayerMoveEvent event) {
        if (event.hasChangedBlock()) {
            engine.fire(Trigger.WALK, event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        engine.fire(Trigger.TELEPORT, event.getPlayer());
    }

    /** Before anything else looks for a command that doesn't exist. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        engine.fire(Trigger.COMMAND, event.getPlayer(), null, event);
    }
}
