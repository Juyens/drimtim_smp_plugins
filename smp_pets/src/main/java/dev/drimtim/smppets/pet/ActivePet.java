package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.model.PetModel;
import dev.drimtim.smppets.storage.OwnedPet;
import java.util.HashSet;
import java.util.Set;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** A pet that is out in the world. */
public final class ActivePet {

    private static final double HURRY_SPEED = 1.5;
    private static final double NAME_GAP = 0.3;
    private static final double SWIM_SPEED = 0.12;
    private static final double PUNCH_SPEED = 0.3;
    private static final int COMBO_TICKS = 60;

    /**
     * Past this many blocks the pet is summoned again instead of teleported. BetterModel goes
     * through every block between two positions of a hitbox, loading chunks on the way, so
     * moving a pet across the map would freeze the server.
     */
    private static final double FAR = 48;

    private final Player owner;
    private final PetType type;
    private final Pig body;
    private final TextDisplay label;
    private final PetModel model;
    private final Set<String> passives = new HashSet<>();
    private OwnedPet data;
    private int combo;
    private int lastHitTick;
    private boolean sitting;

    ActivePet(Player owner, PetType type, OwnedPet data, Pig body, TextDisplay label, PetModel model) {
        this.owner = owner;
        this.type = type;
        this.data = data;
        this.body = body;
        this.label = label;
        this.model = model;

        double height = type.nameHeight() == null ? model.height() + NAME_GAP : type.nameHeight();
        // The label rides the body, so clients move both together without any lag.
        label.setTransformation(new Transformation(
                new Vector3f(0, (float) (height - body.getHeight()), 0),
                new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf()));
        body.addPassenger(label);
    }

    public Player owner() {
        return owner;
    }

    public PetType type() {
        return type;
    }

    public OwnedPet data() {
        return data;
    }

    /** Hits in a row without more than a few seconds between them. */
    public int combo() {
        return body.getServer().getCurrentTick() - lastHitTick > COMBO_TICKS ? 0 : combo;
    }

    public void addHit() {
        combo = combo() + 1;
        lastHitTick = body.getServer().getCurrentTick();
    }

    public void endCombo() {
        combo = 0;
    }

    /** Ids of the passive abilities that are on. */
    public Set<String> passives() {
        return passives;
    }

    public boolean isSitting() {
        return sitting;
    }

    public void setSitting(boolean sitting) {
        this.sitting = sitting;
        if (sitting) {
            dismount();
            body.getPathfinder().stopPathfinding();
        }
    }

    public void animate(String animation) {
        model.animate(animation);
    }

    public boolean mount() {
        if (owner.isInsideVehicle() || !owner.getWorld().equals(body.getWorld())) {
            return false;
        }
        sitting = false;
        body.getPathfinder().stopPathfinding();
        return model.mount(owner, type.mount());
    }

    public void dismount() {
        if (model.isMountedBy(owner)) {
            model.dismount(owner);
        }
    }

    public boolean isMounted() {
        return model.isMountedBy(owner);
    }

    void update(OwnedPet data, Component name) {
        this.data = data;
        label.text(name);
    }

    /** False when something took part of the pet away, or it was left behind, and it has to be summoned again. */
    boolean isIntact() {
        return body.isValid() && label.isValid() && model.isOpen() && body.getWorld().equals(owner.getWorld())
                && (sitting || isMounted() || distance() <= FAR);
    }

    private double distance() {
        return body.getLocation().distance(owner.getLocation());
    }

    /** Where it is sitting, or null if it isn't or that place is no longer reachable. */
    @Nullable Location waitingSpot() {
        return sitting && body.isValid() && body.getWorld().equals(owner.getWorld()) ? body.getLocation() : null;
    }

    /** A push away from whoever hit it. It takes no damage. */
    void punch(Player attacker) {
        play(type.sounds().hurt());
        Vector away = body.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
        if (!sitting && !isMounted() && away.lengthSquared() > 1.0E-4) {
            body.setVelocity(away.normalize().multiply(PUNCH_SPEED).setY(PUNCH_SPEED));
        }
    }

    void playAmbient() {
        play(type.sounds().ambient());
    }

    private void play(@Nullable Sound sound) {
        if (sound != null) {
            body.getWorld().playSound(sound, body.getX(), body.getY(), body.getZ());
        }
    }

    void tick(Follow follow) {
        // The name would be in the rider's face.
        float range = isMounted() ? 0 : 1;
        if (label.getViewRange() != range) {
            label.setViewRange(range);
        }
        if (body.isInWater() && !isMounted()) {
            body.setVelocity(body.getVelocity().setY(SWIM_SPEED));
        }
        switch (follow.decide(sitting, isMounted(), distance())) {
            case STAY -> body.getPathfinder().stopPathfinding();
            case WALK -> body.getPathfinder().moveTo(owner, 1);
            case HURRY -> body.getPathfinder().moveTo(owner, HURRY_SPEED);
            case TELEPORT -> catchUp();
        }
    }

    /** Waits while the owner is flying or falling, since there is nowhere to stand. */
    private void catchUp() {
        Location spot = SafeSpot.near(owner);
        if (spot == null) {
            return;
        }
        body.getPathfinder().stopPathfinding();
        body.removePassenger(label);
        body.setFallDistance(0);
        body.teleport(spot);
        label.teleport(spot);
        body.addPassenger(label);
    }

    void remove() {
        dismount();
        model.close();
        label.remove();
        body.remove();
    }
}
