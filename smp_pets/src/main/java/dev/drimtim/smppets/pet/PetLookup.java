package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.api.ActivePetLookup;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** Answers other plugins. */
public final class PetLookup implements ActivePetLookup {

    private final ActivePets pets;
    private final PetBodies bodies;

    public PetLookup(ActivePets pets, PetBodies bodies) {
        this.pets = pets;
        this.bodies = bodies;
    }

    @Override
    public Optional<String> petOf(Player player) {
        return Optional.ofNullable(pets.of(player)).map(pet -> pet.type().id());
    }

    @Override
    public OptionalInt levelOf(Player player) {
        ActivePet pet = pets.of(player);
        return pet == null ? OptionalInt.empty() : OptionalInt.of(pet.data().level());
    }

    @Override
    public Optional<UUID> ownerOf(Entity entity) {
        return Optional.ofNullable(bodies.ownerOf(entity));
    }
}
