package dev.drimtim.smppets.ability;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/** When each ability can be used again. Survives putting the pet away and taking it out. */
public final class Cooldowns {

    private static final int CLEANUP_SIZE = 1000;

    private final Map<String, Long> readyAt = new HashMap<>();
    private final Clock clock;

    public Cooldowns(Clock clock) {
        this.clock = clock;
    }

    public boolean isReady(String key) {
        return readyAt.getOrDefault(key, 0L) <= clock.millis();
    }

    public void start(String key, double seconds) {
        if (seconds <= 0) {
            return;
        }
        long now = clock.millis();
        if (readyAt.size() >= CLEANUP_SIZE) {
            readyAt.values().removeIf(time -> time <= now);
        }
        readyAt.put(key, now + Math.round(seconds * 1000));
    }
}
