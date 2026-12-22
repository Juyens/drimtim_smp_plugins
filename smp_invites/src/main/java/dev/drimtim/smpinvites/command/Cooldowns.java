package dev.drimtim.smpinvites.command;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Limits how often each player can run a command. Only used from the main thread. */
final class Cooldowns {

    private final Map<UUID, Instant> readyAt = new HashMap<>();
    private final Clock clock;

    Cooldowns(Clock clock) {
        this.clock = clock;
    }

    /** Starts the cooldown and returns zero, or returns the time left if it is still active. */
    Duration tryUse(UUID player, Duration cooldown) {
        Instant now = clock.instant();
        readyAt.values().removeIf(ready -> !ready.isAfter(now));
        Instant ready = readyAt.get(player);
        if (ready != null) {
            return Duration.between(now, ready);
        }
        if (cooldown.isPositive()) {
            readyAt.put(player, now.plus(cooldown));
        }
        return Duration.ZERO;
    }
}
