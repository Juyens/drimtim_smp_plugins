package dev.drimtim.smpinvsee;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class InvSeeContainerTest {

    private static int[] slots(int from, int to) {
        return IntStream.range(from, to).map(InvSeeContainer::slotAt).toArray();
    }

    @Test
    void armorAndOffHandGoFirst() {
        int filler = InvSeeContainer.FILLER;
        assertArrayEquals(new int[] {39, 38, 37, 36, filler, 40, filler, filler, filler}, slots(0, 9));
    }

    @Test
    void mainInventoryKeepsItsPlace() {
        assertArrayEquals(IntStream.range(9, 36).toArray(), slots(9, 36));
    }

    @Test
    void hotbarGoesLast() {
        assertArrayEquals(IntStream.range(0, 9).toArray(), slots(36, 45));
    }

    @Test
    void everySlotAppearsOnce() {
        int[] shown = IntStream.of(slots(0, InvSeeContainer.SIZE)).filter(slot -> slot != InvSeeContainer.FILLER).sorted().toArray();
        assertEquals(41, shown.length);
        assertArrayEquals(IntStream.range(0, 41).toArray(), shown);
    }
}
