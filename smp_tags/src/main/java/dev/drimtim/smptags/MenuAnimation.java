package dev.drimtim.smptags;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * A tag that moves in the menu, where the text can't change. Each letter has every moment of a
 * piece, and the shader of the pack shows the one that corresponds.
 *
 * @param left the width of the left end, in pixels of the game, as the other two
 * @param images for each number of tiles, the text that draws the tag
 */
record MenuAnimation(int left, int tile, int right, Map<Integer, String> images) {

    /** As long as the animations last. The shader has the same numbers. */
    static final int TICKS = 64;
    private static final int MOMENTS = TICKS / 2;
    /** The button doesn't fit more. */
    private static final int LONGEST = 112;
    private static final int WIDEST = 32;
    private static final int MARK_RED = 3;
    private static final int MARK_GREEN = 216;

    private static final char FIRST_SPACE = '\uE000';
    private static final char FIRST_SHEET = '\uE010';

    /**
     * Where to put the name over the image.
     *
     * @param back from the end of the image to the name
     * @param forward from the end of the name to the end of the image
     * @param width the one of the image, which is what the whole text takes
     */
    record Place(String image, int back, int forward, int width) {}

    @Nullable Place around(int name) {
        int tiles = Math.ceilDiv(name, tile);
        String image = images.get(tiles);
        if (image == null) {
            return null;
        }
        int before = (tiles * tile - name) / 2;
        int back = tiles * tile + right - before;
        return new Place(image, back, back - name, left + tiles * tile + right);
    }

    /** A grid with the moments of a piece. */
    private record Sheet(List<Integer> pieces) {}

    /** The images to add to a font for one part of the tag. */
    record Sheets(BufferedImage image, int height, List<String> rows) {}

    /** What goes in the pack, besides the texts. */
    record Result(MenuAnimation animation, List<Sheets> sheets, Map<String, Integer> spaces) {}

    /**
     * @param parts a grid with the pieces of each part
     * @param columns how many pieces each row of those grids has
     * @param sizes the size of a piece of each part, in pixels of the images
     * @param frames for each number of tiles, the pieces of each tick
     * @return null if the shader can't show this animation
     */
    static @Nullable Result build(
            String id, List<BufferedImage> parts, int columns, List<int[]> sizes, Map<Integer, List<int[]>> frames) {
        int height = sizes.getFirst()[1];
        boolean detailed = height == 32;
        if (height != 16 && !detailed || sizes.stream().anyMatch(size -> size[0] > WIDEST)) {
            return null;
        }
        int scale = detailed ? 2 : 1;
        int across = detailed ? 6 : 4;
        int down = detailed ? 6 : 8;
        int tile = sizes.get(1)[0] / scale;
        List<Map<Sheet, Integer>> found = List.of(new HashMap<>(), new HashMap<>(), new HashMap<>());
        List<List<Sheet>> order = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        Map<Integer, List<int[]>> uses = new HashMap<>();
        for (Map.Entry<Integer, List<int[]>> entry : frames.entrySet()) {
            int tiles = entry.getKey();
            if (tiles * tile > LONGEST + tile) {
                continue;
            }
            if (entry.getValue().size() != TICKS) {
                return null;
            }
            List<int[]> letters = new ArrayList<>();
            for (int i = 0; i < tiles + 2; i++) {
                int part = i == 0 ? 0 : i == tiles + 1 ? 2 : 1;
                int position = i;
                int start = firstRotation(moment -> entry.getValue().get(moment * 2)[position]);
                List<Integer> pieces = new ArrayList<>();
                for (int moment = 0; moment < MOMENTS; moment++) {
                    pieces.add(entry.getValue().get((moment + start) % MOMENTS * 2)[position]);
                }
                // Pieces that do the same at different moments share their sheet.
                Sheet sheet = new Sheet(pieces);
                int number = found.get(part).computeIfAbsent(sheet, added -> {
                    order.get(part).add(added);
                    return order.get(part).size() - 1;
                });
                letters.add(new int[] {part, number, (MOMENTS - start) % MOMENTS});
            }
            uses.put(tiles, letters);
        }

        List<Sheets> sheets = new ArrayList<>();
        Map<String, Integer> spaces = new HashMap<>();
        int[] first = new int[3];
        int next = FIRST_SHEET;
        for (int part = 0; part < 3; part++) {
            int width = sizes.get(part)[0];
            first[part] = next;
            List<String> rows = new ArrayList<>();
            List<Sheet> drawn = order.get(part);
            int perRow = Math.clamp(drawn.size(), 1, 8);
            BufferedImage image = new BufferedImage(
                    perRow * across * width, Math.ceilDiv(drawn.size(), perRow) * down * height, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < drawn.size(); i++) {
                int x = i % perRow * across * width;
                int y = i / perRow * down * height;
                for (int moment = 0; moment < MOMENTS; moment++) {
                    int piece = drawn.get(i).pieces().get(moment);
                    copy(parts.get(part), piece % columns * width, piece / columns * height, width, height,
                            image, x + moment % across * width, y + moment / across * height);
                }
                // The game measures up to the last column with something, so there is always something.
                int corner = x + across * width - 1;
                if (image.getRGB(corner, y) >>> 24 == 0) {
                    image.setRGB(corner, y, 0x01000000);
                }
            }
            for (int from = 0; from < drawn.size(); from += perRow) {
                StringBuilder row = new StringBuilder();
                for (int i = from; i < from + perRow; i++) {
                    row.append(i < drawn.size() ? (char) (next + i) : '\0');
                }
                rows.add(row.toString());
            }
            next += drawn.size();
            sheets.add(new Sheets(image, down * height / scale, rows));
            // The game moves forward the whole sheet and a pixel more, but only a piece is seen.
            spaces.put(String.valueOf((char) (FIRST_SPACE + part)), width / scale - across * width / scale - 1);
        }

        Map<Integer, String> images = new HashMap<>();
        uses.forEach((tiles, letters) -> {
            StringBuilder text = new StringBuilder("<font:smptags:menu/" + id + ">");
            for (int[] letter : letters) {
                int code = letter[2] + 32 * (sizes.get(letter[0])[0] - 1) + (detailed ? 1024 : 0);
                text.append("<color:#%02x%02x%02x>".formatted(MARK_RED, MARK_GREEN + code / 256, code % 256))
                        .append((char) (first[letter[0]] + letter[1]))
                        .append("</color>")
                        .append((char) (FIRST_SPACE + letter[0]));
            }
            images.put(tiles, text.append("</font>").toString());
        });
        return new Result(
                new MenuAnimation(sizes.getFirst()[0] / scale, tile, sizes.getLast()[0] / scale, Map.copyOf(images)),
                sheets, spaces);
    }

    /** Where to start so that the same sequence always looks the same, whatever its first moment. */
    private static int firstRotation(IntUnaryOperator sequence) {
        int best = 0;
        for (int start = 1; start < MOMENTS; start++) {
            for (int i = 0; i < MOMENTS; i++) {
                int difference = sequence.applyAsInt((start + i) % MOMENTS) - sequence.applyAsInt((best + i) % MOMENTS);
                if (difference != 0) {
                    best = difference < 0 ? start : best;
                    break;
                }
            }
        }
        return best;
    }

    private static void copy(
            BufferedImage from, int fromX, int fromY, int width, int height, BufferedImage to, int toX, int toY) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                to.setRGB(toX + x, toY + y, from.getRGB(fromX + x, fromY + y));
            }
        }
    }
}
