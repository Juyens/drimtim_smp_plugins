package dev.drimtim.smppack;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which packs each online player has loaded.
 *
 * <p>Packs are tracked one by one because replacing a pack reports the new one as loaded and the
 * old one as discarded, in either order. Safe to read from any thread: placeholders are often
 * resolved off the main one.
 */
final class PackTracker {

    private final Map<UUID, Set<UUID>> loadedPacks = new ConcurrentHashMap<>();

    void loaded(UUID player, UUID pack) {
        loadedPacks.computeIfAbsent(player, _ -> ConcurrentHashMap.newKeySet()).add(pack);
    }

    void unloaded(UUID player, UUID pack) {
        loadedPacks.computeIfPresent(player, (_, packs) -> {
            packs.remove(pack);
            return packs.isEmpty() ? null : packs;
        });
    }

    void forget(UUID player) {
        loadedPacks.remove(player);
    }

    boolean hasPack(UUID player) {
        return loadedPacks.containsKey(player);
    }
}
