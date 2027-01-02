package dev.drimtim.smppets.frame;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Turns the images of a folder into frames, and into the resource pack that shows them. Another
 * plugin has to send that pack to the players.
 *
 * <p>An image is a left end, a middle and a right end, one next to the other. The box takes the
 * 29 rows after the first 3, and the rest is for whatever sticks out.
 */
public final class FramePack {

    private static final String EXTENSION = ".png";
    private static final int HEIGHT = 37;
    private static final int MAX_MIDDLE = 128;

    /**
     * From the base of a line to the top of the image. It puts two lines of text, which are
     * above the base of the last one, in the middle of the box.
     */
    private static final int ASCENT = 25;

    /** The format of the resource packs of Minecraft 26.2. */
    private static final int PACK_FORMAT = 88;

    private FramePack() {
    }

    /**
     * @param folder the images, whose names are the ids of the frames
     * @param pack where to write the resource pack, which is left alone if nothing changed
     */
    public static Map<String, Frame> build(Path folder, Path pack, Logger logger) throws IOException {
        Map<String, Frame> frames = new HashMap<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes); Stream<Path> found = Files.list(folder)) {
            write(zip, "pack.mcmeta", packInfo().toString().getBytes(StandardCharsets.UTF_8));
            List<Path> images = found.filter(path -> path.toString().endsWith(EXTENSION)).sorted().toList();
            for (Path image : images) {
                String name = image.getFileName().toString();
                String id = name.substring(0, name.length() - EXTENSION.length());
                String mistake = id.matches("[a-z0-9_]{1,32}") ? null : "its name must use only a-z, 0-9 and _";
                BufferedImage picture = mistake == null ? ImageIO.read(image.toFile()) : null;
                if (mistake == null) {
                    mistake = mistakeIn(picture);
                }
                if (mistake != null || picture == null) {
                    logger.error("frames/{}: {}. This frame was left out", name, mistake);
                    continue;
                }
                Frame frame = new Frame(id, picture.getWidth() - 2 * Frame.END);
                add(zip, frame, picture);
                frames.put(id, frame);
            }
        }
        if (Files.notExists(pack) || !Arrays.equals(Files.readAllBytes(pack), bytes.toByteArray())) {
            // Moved at the end, so that nobody reads half a pack.
            Path written = Files.write(pack.resolveSibling(pack.getFileName() + ".tmp"), bytes.toByteArray());
            Files.move(written, pack, StandardCopyOption.REPLACE_EXISTING);
        }
        return Map.copyOf(frames);
    }

    private static @Nullable String mistakeIn(@Nullable BufferedImage image) {
        if (image == null) {
            return "it is not a PNG image";
        }
        int middle = image.getWidth() - 2 * Frame.END;
        if (image.getHeight() != HEIGHT || middle < 1 || middle > MAX_MIDDLE || Integer.bitCount(middle) != 1) {
            return "it must be " + HEIGHT + " pixels tall and " + 2 * Frame.END
                    + " plus 16, 32, 64 or 128 pixels wide, as frames/default.png";
        }
        return null;
    }

    private static void add(ZipOutputStream zip, Frame frame, BufferedImage image) throws IOException {
        JsonArray providers = new JsonArray();
        JsonObject advances = new JsonObject();
        advances.addProperty(String.valueOf(Frame.BACK), -1);
        JsonObject space = new JsonObject();
        space.addProperty("type", "space");
        space.add("advances", advances);
        providers.add(space);

        part(zip, providers, frame, image, "left", Frame.LEFT, 0, Frame.END);
        part(zip, providers, frame, image, "middle", Frame.MIDDLE, Frame.END, frame.middle());
        part(zip, providers, frame, image, "right", Frame.RIGHT, Frame.END + frame.middle(), Frame.END);
        // Taken one after the other, so that a longer name goes on with the same drawing.
        int from = Frame.END;
        for (int width = frame.middle() / 2; width > 0; width /= 2) {
            part(zip, providers, frame, image, "piece_" + width, Frame.piece(width), from, width);
            from += width;
        }
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        write(zip, "assets/smppets/font/frames/" + frame.id() + ".json",
                font.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void part(
            ZipOutputStream zip, JsonArray providers, Frame frame, BufferedImage image, String name, char letter,
            int from, int width) throws IOException {
        BufferedImage part = new BufferedImage(width, image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                part.setRGB(x, y, image.getRGB(from + x, y));
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(part, "png", png);
        String file = "font/frames/" + frame.id() + "/" + name + EXTENSION;
        write(zip, "assets/smppets/textures/" + file, png.toByteArray());

        JsonArray characters = new JsonArray();
        characters.add(String.valueOf(letter));
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", "smppets:" + file);
        provider.addProperty("height", image.getHeight());
        provider.addProperty("ascent", ASCENT);
        provider.add("chars", characters);
        providers.add(provider);
    }

    private static JsonObject packInfo() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "SMPPets");
        pack.addProperty("min_format", PACK_FORMAT);
        pack.addProperty("max_format", PACK_FORMAT);
        JsonObject info = new JsonObject();
        info.add("pack", pack);
        return info;
    }

    private static void write(ZipOutputStream zip, String name, byte[] content) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        // The same images always give the same file.
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(content);
    }
}
