package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.storage.OwnerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** The data of the players who are online. Used from the main thread only. */
public final class OwnerCache {

    private final Map<UUID, OwnerData> online = new HashMap<>();
    private final List<Consumer<OwnerData>> listeners = new ArrayList<>();

    /** Null while it is still loading. */
    public @Nullable OwnerData of(Player player) {
        return online.get(player.getUniqueId());
    }

    public void onChange(Consumer<OwnerData> listener) {
        listeners.add(listener);
    }

    public void start(OwnerData data) {
        online.put(data.id(), data);
        listeners.forEach(listener -> listener.accept(data));
    }

    /** Replaces what is known about a player, unless they have left. */
    public void update(OwnerData data) {
        if (online.replace(data.id(), data) != null) {
            listeners.forEach(listener -> listener.accept(data));
        }
    }

    public void forget(Player player) {
        online.remove(player.getUniqueId());
    }
}
