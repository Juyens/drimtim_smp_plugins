package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PageTest {

    private static final List<Integer> THIRTEEN = IntStream.rangeClosed(1, 13).boxed().toList();

    @Test
    void splitsInPages() {
        Page<Integer> first = Page.of(THIRTEEN, 12, 1);
        Page<Integer> last = Page.of(THIRTEEN, 12, 2);

        assertEquals(THIRTEEN.subList(0, 12), first.items());
        assertEquals(List.of(13), last.items());
        assertEquals(2, first.total());
        assertTrue(first.hasNext() && !first.hasPrevious());
        assertTrue(last.hasPrevious() && !last.hasNext());
    }

    @Test
    void fullPageDoesNotAddAnEmptyOne() {
        assertEquals(1, Page.of(THIRTEEN.subList(0, 12), 12, 1).total());
    }

    @Test
    void goesToTheClosestPage() {
        assertEquals(2, Page.of(THIRTEEN, 12, 9).number());
        assertEquals(1, Page.of(THIRTEEN, 12, 0).number());
    }

    @Test
    void worksWithoutTags() {
        Page<Integer> page = Page.of(List.of(), 12, 1);

        assertEquals(List.of(), page.items());
        assertEquals(1, page.total());
        assertFalse(page.hasNext() || page.hasPrevious());
    }
}
