package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JoinProtectionTest {

    private static final UUID PLAYER = new UUID(0, 1);
    private static final Duration MAX = Duration.ofSeconds(30);

    // Close to the limit, since System.nanoTime() may overflow while the server runs.
    private long now = Long.MAX_VALUE - 5;
    private final JoinProtection protection = new JoinProtection(MAX, () -> now);

    @Test
    void coversOnlyWhoJoined() {
        protection.start(PLAYER);
        assertTrue(protection.isProtected(PLAYER));
        assertFalse(protection.isProtected(new UUID(0, 2)));
    }

    @Test
    void endsWhenThePackIsDone() {
        protection.start(PLAYER);
        protection.end(PLAYER);
        assertFalse(protection.isProtected(PLAYER));
    }

    @Test
    void runsOutByItself() {
        protection.start(PLAYER);
        now += MAX.toNanos() - 1;
        assertTrue(protection.isProtected(PLAYER));
        now += 1;
        assertFalse(protection.isProtected(PLAYER));
    }

    @Test
    void joiningAgainStartsOver() {
        protection.start(PLAYER);
        now += MAX.toNanos();
        protection.start(PLAYER);
        assertTrue(protection.isProtected(PLAYER));
    }

    @Test
    void zeroTurnsItOff() {
        JoinProtection off = new JoinProtection(Duration.ZERO, () -> now);
        off.start(PLAYER);
        assertFalse(off.isProtected(PLAYER));
    }
}
