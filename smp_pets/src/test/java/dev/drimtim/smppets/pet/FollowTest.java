package dev.drimtim.smppets.pet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FollowTest {

    private final Follow follow = new Follow(4, 9, 18);

    @Test
    void reactsToTheDistance() {
        assertEquals(Follow.Action.STAY, follow.decide(false, false, 4));
        assertEquals(Follow.Action.WALK, follow.decide(false, false, 4.1));
        assertEquals(Follow.Action.HURRY, follow.decide(false, false, 9.1));
        assertEquals(Follow.Action.TELEPORT, follow.decide(false, false, 18.1));
    }

    @Test
    void waitsWhileSittingOrMounted() {
        assertEquals(Follow.Action.STAY, follow.decide(true, false, 100));
        assertEquals(Follow.Action.STAY, follow.decide(false, true, 100));
    }
}
