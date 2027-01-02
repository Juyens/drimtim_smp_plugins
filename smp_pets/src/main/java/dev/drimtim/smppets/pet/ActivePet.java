package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.model.PetModel;
import dev.drimtim.smppets.storage.OwnedPet;
import java.util.HashSet;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** A pet that is out in the world. */
public final class ActivePet {

    private static final double HURRY_SPEED = 1.5;
    private static final double NAME_GAP = 0.25;
    private static final double SWIM_SPEED = 0.12;

    private final Player owner;
    private final PetType type;
    private final Pig body;
    private final TextDisplay label;
    private final PetModel model;
    private final Set<String> passives = new HashSet<>();
    private OwnedPet data;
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

    /** False when something took part of the pet away and it has to be summoned again. */
    boolean isIntact() {
        return body.isValid() && label.isValid() && model.isOpen() && body.getWorld().equals(owner.getWorld());
    }

    /** Where it is sitting, or null if it isn't or that place is no longer reachable. */
    @Nullable Location waitingSpot() {
        return sitting && body.isValid() && body.getWorld().equals(owner.getWorld()) ? body.getLocation() : null;
    }

    void tick(Follow follow) {
        if (body.isInWater() && !isMounted()) {
            body.setVelocity(body.getVelocity().setY(SWIM_SPEED));
        }
        double distance = body.getLocation().distance(owner.getLocation());
        switch (follow.decide(sitting, isMounted(), distance)) {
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
