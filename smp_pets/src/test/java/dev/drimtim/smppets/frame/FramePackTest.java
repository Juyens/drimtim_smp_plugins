package dev.drimtim.smppets.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

class FramePackTest {

    @TempDir
    private Path root;
    private Path folder;
    private Path pack;

    @BeforeEach
    void copyBundledFrame() throws IOException {
        folder = Files.createDirectory(root.resolve("frames"));
        pack = root.resolve("pack.zip");
        try (InputStream image = FramePackTest.class.getResourceAsStream("/frames/default.png")) {
            Files.copy(Objects.requireNonNull(image), folder.resolve("default.png"));
        }
    }

    @Test
    void cutsTheImageInPieces() throws IOException {
        assertEquals(Map.of("default", new Frame("default", 64)), build());

        BufferedImage whole = ImageIO.read(folder.resolve("default.png").toFile());
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            assertNotNull(zip.getEntry("pack.mcmeta"));
            assertNotNull(zip.getEntry("assets/smppets/font/frames/default.json"));
            assertSamePixels(whole, 0, part(zip, "left"));
            assertSamePixels(whole, 16, part(zip, "middle"));
            assertSamePixels(whole, 80, part(zip, "right"));
            assertSamePixels(whole, 16, part(zip, "piece_32"));
            assertSamePixels(whole, 48, part(zip, "piece_16"));
            assertSamePixels(whole, 78, part(zip, "piece_1"));
        }
    }

    @Test
    void wrongImagesAreLeftOut() throws IOException {
        Files.writeString(folder.resolve("text.png"), "not an image");
        ImageIO.write(new BufferedImage(96, 20, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve("short.png").toFile());
        ImageIO.write(new BufferedImage(90, 37, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve("odd.png").toFile());
        ImageIO.write(new BufferedImage(96, 37, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve("Bad Name.png").toFile());

        assertEquals(Set.of("default"), build().keySet());
    }

    @Test
    void packStaysTheSameUntilAnImageChanges() throws IOException {
        build();
        FileTime old = FileTime.fromMillis(1000);
        Files.setLastModifiedTime(pack, old);
        build();
        assertEquals(old, Files.getLastModifiedTime(pack));
    }

    private Map<String, Frame> build() throws IOException {
        return FramePack.build(folder, pack, LoggerFactory.getLogger(FramePackTest.class));
    }

    private static BufferedImage part(ZipFile zip, String name) throws IOException {
        return ImageIO.read(zip.getInputStream(
                zip.getEntry("assets/smppets/textures/font/frames/default/" + name + ".png")));
    }

    private static void assertSamePixels(BufferedImage whole, int from, BufferedImage part) {
        for (int x = 0; x < part.getWidth(); x++) {
            for (int y = 0; y < part.getHeight(); y++) {
                assertEquals(whole.getRGB(from + x, y), part.getRGB(x, y));
            }
        }
    }
}
