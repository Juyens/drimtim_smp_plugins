package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

class AnimationPackTest {

    private static final String BACK = "\uE000";
    private static final String CENTER = "\uE001";
    private static final String JSON = """
            {"height": 16, "ascent": 12, "columns": 2,
             "images": {"left": {"count": 1}, "middle": {"count": 3}, "right": {"count": 1}},
             "frames": {"1": [[0, 0, 0], [0, 2, 0]], "2": [[0, 0, 1, 0]]}}
            """;

    @TempDir
    private Path root;
    private Path folder;
    private Path pack;

    @BeforeEach
    void write() throws IOException {
        folder = Files.createDirectory(root.resolve("animations"));
        pack = root.resolve("pack.zip");
        image("left", 10 * 2, 16);
        // Twice as detailed as the others, which takes the same room in the game.
        image("middle", 16 * 2, 32 * 2);
        image("right", 6 * 2, 16);
    }

    @Test
    void goesThroughTheMomentsOfItsWidth() throws IOException {
        Animation tag = build(JSON).get("star");
        assertNotNull(tag);
        assertEquals(8, tag.tile());
        assertEquals(text("\uE002" + BACK + "\uE003" + BACK + "\uE006" + CENTER), tag.at(0, 7.5f));
        assertEquals(text("\uE002" + BACK + "\uE005" + BACK + "\uE006" + CENTER), tag.at(1, 8));
        assertEquals(tag.at(0, 8), tag.at(2, 8));
        assertEquals(text("\uE002" + BACK + "\uE003" + BACK + "\uE004" + BACK + "\uE006" + CENTER), tag.at(5, 9));
        assertNull(tag.at(0, 17));
    }

    @Test
    void thePackHasAFontForEachTag() throws IOException {
        build(JSON);
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            String font = new String(
                    zip.getInputStream(zip.getEntry("assets/smptags/font/tags/star.json")).readAllBytes(), StandardCharsets.UTF_8);
            // The left end is 4 pixels wider, minus the one that the game adds after the right end.
            assertTrue(font.contains("\"" + CENTER + "\":3"), font);
            assertTrue(font.contains("[\"\uE003\uE004\",\"\uE005\\u0000\"]"), font);
            assertNotNull(zip.getEntry("assets/smptags/textures/font/tags/star_middle.png"));
        }
    }

    @Test
    void mistakesOnlyAffectTheirTag() throws IOException {
        assertEquals(Map.of(), build(JSON.replace("[0, 2, 0]", "[0, 3, 0]")));
        assertEquals(Map.of(), build(JSON.replace("[0, 2, 0]", "[0, 2]")));
        assertEquals(Map.of(), build(JSON.replace("\"columns\": 2", "\"columns\": 3")));
        assertEquals(Map.of(), build("nonsense"));
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            assertEquals(2, zip.size());
        }
    }

    @Test
    void withoutTheFolderThereIsNoPack() throws IOException {
        assertEquals(Map.of(), AnimationPack.build(root.resolve("none"), pack, NOPLogger.NOP_LOGGER));
        assertTrue(Files.notExists(pack));
    }

    private Map<String, Animation> build(String json) throws IOException {
        Files.writeString(folder.resolve("star.json"), json);
        return AnimationPack.build(folder, pack, NOPLogger.NOP_LOGGER);
    }

    private static String text(String letters) {
        return "<font:smptags:tags/star>" + letters + "</font>";
    }

    private void image(String part, int width, int height) throws IOException {
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png",
                folder.resolve("star_" + part + ".png").toFile());
    }
}
