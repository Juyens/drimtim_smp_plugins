package dev.drimtim.smppets.model;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** The model worn by one pet. Used from the main thread only. */
public interface PetModel {

    /** False once the model is gone, such as after its plugin reloads. */
    boolean isOpen();

    /** From the ground to the top of the model, in blocks. */
    double height();

    /** Plays an animation once, if the model has it. */
    void animate(String animation);

    /** @return whether the player is now riding */
    boolean mount(Player player, MountMode mode);

    void dismount(Player player);

    boolean isMountedBy(Player player);

    /** Whether an entity is one of those the model is made of. */
    boolean isPart(Entity entity);

    void close();
}
