package dev.drimtim.smppets.ability;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class CooldownsTest {

    private long now = 1_000_000;

    private final Cooldowns cooldowns = new Cooldowns(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(now);
        }
    });

    @Test
    void waitsForEachAbilityOnItsOwn() {
        assertTrue(cooldowns.isReady("a"));
        cooldowns.start("a", 2.5);
        assertFalse(cooldowns.isReady("a"));
        assertTrue(cooldowns.isReady("b"));
        now += 2499;
        assertFalse(cooldowns.isReady("a"));
        now += 1;
        assertTrue(cooldowns.isReady("a"));
    }

    @Test
    void noCooldownMeansAlwaysReady() {
        cooldowns.start("a", 0);
        assertTrue(cooldowns.isReady("a"));
    }
}
