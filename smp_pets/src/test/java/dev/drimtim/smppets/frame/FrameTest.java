package dev.drimtim.smppets.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.TextComponent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class FrameTest {

    @ParameterizedTest
    @CsvSource({"16", "32", "64", "128"})
    void fitsEveryWidthToThePixel(int middle) {
        Frame frame = new Frame("fire", middle);
        for (int inside = 0; inside <= 400; inside++) {
            assertEquals(inside + 2 * Frame.END, width(frame, inside), "inside " + inside);
        }
    }

    @Test
    void hasItsOwnFont() {
        assertEquals("smppets:frames/fire", new Frame("fire", 64).font().asString());
    }

    /** Adds up the parts as the game does: each one leaves a pixel, and BACK takes it away. */
    private static int width(Frame frame, int inside) {
        String parts = ((TextComponent) frame.draw(inside)).content();
        assertTrue(parts.charAt(0) == Frame.LEFT && parts.charAt(parts.length() - 1) == Frame.RIGHT);
        int width = 0;
        for (char part : parts.toCharArray()) {
            width += switch (part) {
                case Frame.LEFT, Frame.RIGHT -> Frame.END + 1;
                case Frame.MIDDLE -> frame.middle() + 1;
                case Frame.BACK -> -1;
                default -> (1 << (part - Frame.FIRST_PIECE)) + 1;
            };
        }
        return width - 1;
    }
}
