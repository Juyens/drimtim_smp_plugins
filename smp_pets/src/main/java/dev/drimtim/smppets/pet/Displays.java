package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.model.PetModels;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Pets on show that don't belong to anyone. They are saved with the world, and BetterModel
 * puts their model back when they load.
 */
public final class Displays {

    private final NamespacedKey key;
    private final PetModels models;

    public Displays(Plugin plugin, PetModels models) {
        this.key = new NamespacedKey(plugin, "display");
        this.models = models;
    }

    /** @return whether the model could be shown */
    public boolean create(Location location, PetType type) {
        Location spot = location.clone();
        spot.setPitch(0);
        ArmorStand stand = spot.getWorld().spawn(spot, ArmorStand.class, created -> {
            created.setInvisible(true);
            created.setInvulnerable(true);
            created.setGravity(false);
            created.setMarker(true);
            created.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.id());
        });
        if (models.attach(stand, type.look(null), player -> { }) == null) {
            stand.remove();
            return false;
        }
        return true;
    }

    public int removeNear(Player player, double radius) {
        int removed = 0;
        for (ArmorStand stand : player.getWorld().getNearbyEntitiesByType(
                ArmorStand.class, player.getLocation(), radius)) {
            if (stand.getPersistentDataContainer().has(key)) {
                stand.remove();
                removed++;
            }
        }
        return removed;
    }
}
