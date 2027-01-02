package dev.drimtim.smppets.api;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** Tells other plugins which pets are out. Get it from Bukkit's {@code ServicesManager}. */
public interface ActivePetLookup {

    /** The id of the pet a player has out. */
    Optional<String> petOf(Player player);

    OptionalInt levelOf(Player player);

    /** Whose pet an entity is, or empty if it is not a pet. */
    Optional<UUID> ownerOf(Entity entity);
}
