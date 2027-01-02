package dev.drimtim.smppets.pet;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Keeps the mob under the model from being treated like an ordinary pig, and passes clicks on. */
public final class PetProtection implements Listener {

    private final PetBodies bodies;
    private final ActivePets pets;

    public PetProtection(PetBodies bodies, ActivePets pets) {
        this.bodies = bodies;
        this.pets = pets;
    }

    /** Regions that block animals would otherwise block pets. Use disabled-worlds for that. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.isCancelled() && bodies.isPet(event.getEntity())) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetEvent event) {
        if (event.getTarget() != null) {
            protect(event.getTarget(), event);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortal(EntityPortalEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTransform(EntityTransformEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLeash(PlayerLeashEntityEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent event) {
        UUID owner = bodies.ownerOf(event.getRightClicked());
        if (owner != null) {
            event.setCancelled(true);
            // The same click comes again for the other hand.
            if (event.getHand() == EquipmentSlot.HAND) {
                pets.click(owner, event.getPlayer());
            }
        }
    }

    /** Before the hit happens, so there is no push, no sound and no wear on the weapon. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (bodies.isPet(event.getAttacked()) || pets.isModel(event.getAttacked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onKnockback(EntityKnockbackEvent event) {
        protect(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAt(PlayerInteractAtEntityEvent event) {
        protect(event.getRightClicked(), event);
    }

    /** Damage never gets here, not even /kill, but other plugins can set the health to zero. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(EntityDeathEvent event) {
        if (bodies.isPet(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    private void protect(Entity entity, Cancellable event) {
        if (bodies.isPet(entity)) {
            event.setCancelled(true);
        }
    }
}
