package dev.drimtim.smppack;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Remembers which players just joined and are still waiting for the pack.
 *
 * <p>The protection runs out by itself, so a client that never answers does not keep it. Only for
 * the main thread.
 */
final class JoinProtection {

    private final Map<UUID, Long> startedAt = new HashMap<>();
    private final long maxNanos;
    private final LongSupplier clock;

    /**
     * @param max how long it lasts at most; zero turns it off
     * @param clock the current time in nanoseconds, as {@link System#nanoTime()} gives it
     */
    JoinProtection(Duration max, LongSupplier clock) {
        this.maxNanos = max.toNanos();
        this.clock = clock;
    }

    void start(UUID player) {
        startedAt.put(player, clock.getAsLong());
    }

    void end(UUID player) {
        startedAt.remove(player);
    }

    boolean isProtected(UUID player) {
        Long start = startedAt.get(player);
        if (start == null) {
            return false;
        }
        if (clock.getAsLong() - start < maxNanos) {
            return true;
        }
        startedAt.remove(player);
        return false;
    }
}
