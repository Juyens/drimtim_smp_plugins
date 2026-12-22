package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PackTrackerTest {

    private static final UUID PLAYER = new UUID(0, 1);
    private static final UUID OLD_PACK = new UUID(1, 1);
    private static final UUID NEW_PACK = new UUID(1, 2);

    private final PackTracker tracker = new PackTracker();

    @Test
    void nobodyHasThePackUntilItLoads() {
        assertFalse(tracker.hasPack(PLAYER));
        tracker.unloaded(PLAYER, OLD_PACK);
        assertFalse(tracker.hasPack(PLAYER));
        tracker.loaded(PLAYER, OLD_PACK);
        assertTrue(tracker.hasPack(PLAYER));
        assertFalse(tracker.hasPack(new UUID(0, 2)));
    }

    @Test
    void replacingThePackKeepsThePlayerCovered() {
        tracker.loaded(PLAYER, OLD_PACK);
        tracker.loaded(PLAYER, NEW_PACK);
        tracker.unloaded(PLAYER, OLD_PACK);
        assertTrue(tracker.hasPack(PLAYER));
        tracker.unloaded(PLAYER, NEW_PACK);
        assertFalse(tracker.hasPack(PLAYER));
    }

    @Test
    void leavingForgetsThePlayer() {
        tracker.loaded(PLAYER, OLD_PACK);
        tracker.forget(PLAYER);
        assertFalse(tracker.hasPack(PLAYER));
    }
}
