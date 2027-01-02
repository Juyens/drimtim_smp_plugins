package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.item.ItemSpec;
import org.jspecify.annotations.Nullable;

/**
 * Another look for a pet, either a different model or another texture of the same one.
 *
 * @param permission needed to use it, or null
 */
public record PetSkin(
        String id,
        String name,
        @Nullable String model,
        @Nullable String texture,
        @Nullable String permission,
        Cost cost,
        ItemSpec icon) {
}
