package dev.drimtim.smppets.frame;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;

/**
 * A frame that fits any width: two ends, and a middle that is repeated and then completed with
 * pieces of itself.
 *
 * <p>Its parts are characters of a font of its own, always the same ones. Sharing a font would
 * move them around when a frame is added, and players with the previous resource pack would see
 * parts of other frames.
 *
 * @param middle the width of the middle, a power of two
 */
public record Frame(String id, int middle) {

    /** The width of each end. */
    static final int END = 16;

    static final char LEFT = '\uE000';
    static final char MIDDLE = '\uE001';
    static final char RIGHT = '\uE002';
    /** The game leaves a pixel after each character, and this takes it back. */
    static final char BACK = '\uE003';
    /** The piece of one pixel. The one of two comes next, then the one of four, and so on. */
    static final char FIRST_PIECE = '\uE010';

    Key font() {
        return Key.key("smppets", "frames/" + id);
    }

    /** @param inside the width between both ends */
    public Component draw(int inside) {
        StringBuilder parts = new StringBuilder().append(LEFT);
        int left = Math.max(0, inside);
        for (; left >= middle; left -= middle) {
            parts.append(BACK).append(MIDDLE);
        }
        for (int piece = middle / 2; piece > 0; piece /= 2) {
            if (left >= piece) {
                parts.append(BACK).append(piece(piece));
                left -= piece;
            }
        }
        return Component.text(parts.append(BACK).append(RIGHT).toString()).font(font());
    }

    static char piece(int width) {
        return (char) (FIRST_PIECE + Integer.numberOfTrailingZeros(width));
    }
}
