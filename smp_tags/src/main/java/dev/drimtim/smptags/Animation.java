package dev.drimtim.smptags;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A tag that moves.
 *
 * @param tile the width of the part that repeats, in pixels of the game
 * @param moments for each number of tiles, the text that draws the tag in every moment
 * @param menu how it moves in the menu, or null if it stays still there
 */
record Animation(int tile, Map<Integer, List<String>> moments, @Nullable MenuAnimation menu) {

    /**
     * @param width how wide the name is
     * @return the text to draw, or null if the name is too long for this animation
     */
    @Nullable String at(int tick, float width) {
        List<String> fitting = moments.get((int) Math.ceil(width / tile));
        return fitting == null ? null : fitting.get(Math.floorMod(tick, fitting.size()));
    }
}
