package dev.drimtim.smppets.storage;

import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Everything stored about a player, as it was when it was read. */
public record OwnerData(
        UUID id, String name, Map<String, Integer> fragments, Map<String, OwnedPet> pets, @Nullable String active) {

    public int fragments(String type) {
        return fragments.getOrDefault(type, 0);
    }

    public @Nullable OwnedPet activePet() {
        return active == null ? null : pets.get(active);
    }
}
