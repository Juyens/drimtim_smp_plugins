package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.config.Configuration;
import dev.drimtim.smppets.storage.OwnedPet;
import dev.drimtim.smppets.storage.OwnerData;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Decides which pets a player can use: the ones they unlocked and the ones a permission lends them. */
public final class PetAccess {

    private static final String PERMISSION = "smppets.pet.";

    private final Configuration configuration;

    public PetAccess(Configuration configuration) {
        this.configuration = configuration;
    }

    /** The pet as the player has it, or null if they can't use it. */
    public @Nullable OwnedPet find(Player player, OwnerData data, String pet) {
        OwnedPet stored = data.pets().get(pet);
        if (stored != null && !stored.borrowed()) {
            return stored;
        }
        boolean lent = configuration.settings().petPermissions() && player.hasPermission(PERMISSION + pet);
        if (!lent) {
            return null;
        }
        return stored == null ? OwnedPet.fresh(pet, true) : stored;
    }

    public @Nullable OwnedPet active(Player player, OwnerData data) {
        return data.active() == null ? null : find(player, data, data.active());
    }

    /** Whether it is theirs for good. */
    public static boolean isUnlocked(OwnerData data, String pet) {
        OwnedPet stored = data.pets().get(pet);
        return stored != null && !stored.borrowed();
    }
}
