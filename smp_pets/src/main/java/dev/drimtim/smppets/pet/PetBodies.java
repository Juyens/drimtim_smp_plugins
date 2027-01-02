package dev.drimtim.smppets.pet;

import java.util.UUID;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Creates the real entities behind a pet: a mob that walks, which the model covers, and the
 * texts with its name and frame. None is saved with the world, so none is left over after a crash.
 */
public final class PetBodies {

    private static final double BASE_SPEED = 0.25;
    private static final double PATH_RANGE = 48;

    /** In pixels. The default of 200 breaks long names in two lines. */
    private static final int NAME_WIDTH = 2000;

    private final NamespacedKey key;

    public PetBodies(Plugin plugin) {
        this.key = new NamespacedKey(plugin, "pet");
    }

    public boolean isPet(Entity entity) {
        return entity.getPersistentDataContainer().has(key);
    }

    /** Whose pet this is, or null if it isn't one. */
    public @Nullable UUID ownerOf(Entity entity) {
        String owner = entity.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return owner == null ? null : UUID.fromString(owner);
    }

    Pig spawnBody(Player owner, Location location, double speed) {
        return location.getWorld().spawn(location, Pig.class, CreatureSpawnEvent.SpawnReason.CUSTOM, false, body -> {
            mark(body, owner);
            body.setInvisible(true);
            body.setSilent(true);
            body.setInvulnerable(true);
            body.setCollidable(false);
            body.setRemoveWhenFarAway(false);
            body.setCanPickupItems(false);
            body.setAdult();
            body.setBreed(false);
            body.getServer().getMobGoals().removeAllGoals(body);
            body.getPathfinder().setCanFloat(true);
            base(body, Attribute.MOVEMENT_SPEED, BASE_SPEED * speed);
            base(body, Attribute.FOLLOW_RANGE, PATH_RANGE);
            base(body, Attribute.STEP_HEIGHT, 1);
        });
    }

    PetLabel spawnLabel(Player owner, Location location, boolean framed) {
        return new PetLabel(
                spawnText(owner, location, true), framed ? spawnText(owner, location, false) : null);
    }

    private TextDisplay spawnText(Player owner, Location location, boolean shadowed) {
        return location.getWorld().spawn(location, TextDisplay.class, label -> {
            mark(label, owner);
            label.setBillboard(Display.Billboard.CENTER);
            label.setBackgroundColor(Color.fromARGB(0));
            label.setShadowed(shadowed);
            label.setLineWidth(NAME_WIDTH);
        });
    }

    private void mark(Entity entity, Player owner) {
        entity.setPersistent(false);
        entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, owner.getUniqueId().toString());
    }

    private static void base(Pig body, Attribute attribute, double value) {
        AttributeInstance instance = body.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }
}
