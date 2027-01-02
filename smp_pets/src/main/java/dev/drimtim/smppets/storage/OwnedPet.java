package dev.drimtim.smppets.storage;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A pet a player has unlocked.
 *
 * @param skin the skin in use, or null for the pet's own look
 * @param name the name the player gave it, as MiniMessage, or null
 * @param skins skins paid for with fragments
 */
public record OwnedPet(String pet, int level, @Nullable String skin, @Nullable String name, Set<String> skins) {
}
