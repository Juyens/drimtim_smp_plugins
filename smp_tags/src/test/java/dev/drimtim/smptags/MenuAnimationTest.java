package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MenuAnimationTest {

    private static final int COLUMNS = 4;

    @Test
    void nameStaysInTheMiddle() {
        MenuAnimation tag = build(16, 2).animation();
        // Two tiles of 8 for a name of 11 pixels: 2 before it and 3 after.
        MenuAnimation.Place place = tag.around(11);
        assertNotNull(place);
        assertEquals(10 + 2, 10 + 16 + 6 - place.back());
        assertEquals(10 + 16 + 6, 10 + 2 + 11 + place.forward());
        assertEquals(10 + 16 + 6, place.width());
        assertNull(tag.around(17));
    }

    @Test
    void everyMomentIsInTheSheet() {
        BufferedImage sheet = build(16, 1).sheets().get(1).image();
        assertEquals(8 * 4, sheet.getWidth());
        assertEquals(16 * 8, sheet.getHeight());
        for (int moment = 0; moment < 32; moment++) {
            assertEquals(color(moment / 8), sheet.getRGB(moment % 4 * 8, moment / 4 * 16), "moment " + moment);
        }
    }

    @Test
    void piecesThatDoTheSameLaterShareTheirSheet() {
        MenuAnimation.Result result = build(16, 2);
        assertEquals(List.of("\uE011"), result.sheets().get(1).rows());
        // The first tile starts at the first moment, and the second one 8 moments later.
        String image = result.animation().images().get(2);
        assertEquals("<font:smptags:menu/star><color:#03d920>\uE010</color>\uE000"
                + "<color:#03d8e0>\uE011</color>\uE001<color:#03d8e8>\uE011</color>\uE001"
                + "<color:#03d8a0>\uE012</color>\uE002</font>", image);
        assertEquals(Map.of("\uE000", 10 - 41, "\uE001", 8 - 33, "\uE002", 6 - 25), result.spaces());
    }

    @Test
    void detailedImagesTakeTheSameRoom() {
        MenuAnimation.Result result = build(32, 1);
        assertEquals(5, result.animation().left());
        assertEquals(4, result.animation().tile());
        assertEquals(96, result.sheets().get(1).height());
    }

    @Test
    void othersStayStill() {
        assertNull(MenuAnimation.build("star", parts(20), COLUMNS, sizes(20), frames(64, 1)));
        assertNull(MenuAnimation.build("star", parts(16), COLUMNS, sizes(16), frames(10, 1)));
    }

    private static MenuAnimation.Result build(int height, int tiles) {
        MenuAnimation.Result result =
                MenuAnimation.build("star", parts(height), COLUMNS, sizes(height), frames(64, tiles));
        assertNotNull(result);
        return result;
    }

    private static int color(int piece) {
        return 0xFF000000 | piece + 1;
    }

    private static List<int[]> sizes(int height) {
        return List.of(new int[] {10, height}, new int[] {8, height}, new int[] {6, height});
    }

    private static List<BufferedImage> parts(int height) {
        return sizes(height).stream().map(size -> {
            BufferedImage image = new BufferedImage(size[0] * COLUMNS, height, BufferedImage.TYPE_INT_ARGB);
            for (int x = 0; x < image.getWidth(); x++) {
                for (int y = 0; y < height; y++) {
                    image.setRGB(x, y, color(x / size[0]));
                }
            }
            return image;
        }).toList();
    }

    /** The middle changes every 16 ticks, and each tile goes 16 ticks ahead of the one before. */
    private static Map<Integer, List<int[]>> frames(int ticks, int tiles) {
        List<int[]> moments = new ArrayList<>();
        for (int tick = 0; tick < ticks; tick++) {
            int[] moment = new int[tiles + 2];
            for (int i = 0; i < tiles; i++) {
                moment[i + 1] = (tick / 16 + i) % 4;
            }
            moments.add(moment);
        }
        return Map.of(tiles, moments);
    }
}
