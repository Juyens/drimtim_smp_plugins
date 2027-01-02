package dev.drimtim.smptags;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.slf4j.Logger;

/**
 * Turns the files of a folder into animations, and into the resource pack that shows them. Another
 * plugin has to send that pack to the players.
 *
 * <p>Each tag has a font, where every different piece of its drawings is a letter. What moves is
 * the text, since the game can't animate the images of a font.
 */
final class AnimationPack {

    private static final String EXTENSION = ".json";
    private static final List<String> PARTS = List.of("left", "middle", "right");
    /** The format of the resource packs of Minecraft 26.2. */
    private static final int PACK_FORMAT = 88;

    /** A space of -1, since the game leaves a pixel after each letter. */
    private static final char BACK = '\uE000';
    /** A space that makes up for ends of different width, so the middle stays behind the name. */
    private static final char CENTER = '\uE001';
    private static final char FIRST_PIECE = '\uE002';
    private static final char LAST_PIECE = '\uF8FF';

    private AnimationPack() {
    }

    /**
     * @param folder the animations, whose names are the ids of the tags
     * @param pack where to write the resource pack, which is left alone if nothing changed
     */
    static Map<String, Animation> build(Path folder, Path pack, Logger logger) throws IOException {
        if (Files.notExists(folder)) {
            return Map.of();
        }
        Map<String, Animation> animations = new HashMap<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes); Stream<Path> found = Files.list(folder)) {
            write(zip, "pack.mcmeta", packInfo().toString().getBytes(StandardCharsets.UTF_8));
            write(zip, "assets/minecraft/shaders/core/text.vsh", shader());
            for (Path file : found.filter(path -> path.toString().endsWith(EXTENSION)).sorted().toList()) {
                String name = file.getFileName().toString();
                String id = name.substring(0, name.length() - EXTENSION.length());
                try {
                    animations.put(id, add(zip, folder, id));
                } catch (ConfigException | IOException | RuntimeException e) {
                    logger.error("animations/{}: {}. This tag will not move", name, e.getMessage());
                }
            }
        }
        if (Files.notExists(pack) || !Arrays.equals(Files.readAllBytes(pack), bytes.toByteArray())) {
            // Moved at the end, so that nobody reads half a pack.
            Path written = Files.write(pack.resolveSibling(pack.getFileName() + ".tmp"), bytes.toByteArray());
            Files.move(written, pack, StandardCopyOption.REPLACE_EXISTING);
        }
        return Map.copyOf(animations);
    }

    private record Part(byte[] png, BufferedImage image, int width, int count, int columns, char first) {

        int[] pieceSize() {
            return new int[] {image.getWidth() / columns, image.getHeight() / Math.ceilDiv(count, columns)};
        }
    }

    private static Animation add(ZipOutputStream zip, Path folder, String id) throws IOException, ConfigException {
        if (!id.matches("[a-z0-9_]{1,32}")) {
            throw new ConfigException("its name must use only a-z, 0-9 and _");
        }
        JsonObject json;
        try (Reader reader = Files.newBufferedReader(folder.resolve(id + EXTENSION))) {
            json = JsonParser.parseReader(reader).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new ConfigException("it is not valid JSON");
        }
        int height = json.get("height").getAsInt();
        int columns = json.get("columns").getAsInt();
        List<Part> parts = new ArrayList<>();
        int next = FIRST_PIECE;
        for (String name : PARTS) {
            int count = json.getAsJsonObject("images").getAsJsonObject(name).get("count").getAsInt();
            Part part = read(folder.resolve(id + "_" + name + ".png"), columns, count, height, (char) next);
            next += count;
            if (next > LAST_PIECE) {
                throw new ConfigException("it has too many different images");
            }
            parts.add(part);
        }
        // Read before writing anything, so a mistake doesn't leave half a tag in the pack.
        Map<Integer, List<int[]>> frames = frames(json.getAsJsonObject("frames"), parts);
        MenuAnimation.Result menu = MenuAnimation.build(
                id, parts.stream().map(Part::image).toList(), columns, parts.stream().map(Part::pieceSize).toList(), frames);
        int ascent = json.get("ascent").getAsInt();

        JsonArray providers = new JsonArray();
        providers.add(spaces(Map.of(
                String.valueOf(BACK), -1,
                String.valueOf(CENTER), parts.getFirst().width() - parts.getLast().width() - 1)));
        for (int i = 0; i < PARTS.size(); i++) {
            String image = "font/tags/" + id + "_" + PARTS.get(i) + ".png";
            write(zip, "assets/smptags/textures/" + image, parts.get(i).png());
            providers.add(bitmap(image, height, ascent, characters(parts.get(i))));
        }
        writeFont(zip, "tags/" + id, providers);
        if (menu != null) {
            addMenu(zip, id, menu, ascent);
        }
        return new Animation(parts.get(1).width(), texts(frames, parts, id), menu == null ? null : menu.animation());
    }

    private static void addMenu(ZipOutputStream zip, String id, MenuAnimation.Result menu, int ascent)
            throws IOException {
        JsonArray providers = new JsonArray();
        providers.add(spaces(menu.spaces()));
        for (int i = 0; i < PARTS.size(); i++) {
            MenuAnimation.Sheets sheets = menu.sheets().get(i);
            String image = "font/menu/" + id + "_" + PARTS.get(i) + ".png";
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(sheets.image(), "png", png);
            write(zip, "assets/smptags/textures/" + image, png.toByteArray());
            JsonArray rows = new JsonArray();
            sheets.rows().forEach(rows::add);
            providers.add(bitmap(image, sheets.height(), ascent, rows));
        }
        writeFont(zip, "menu/" + id, providers);
    }

    private static JsonObject spaces(Map<String, Integer> widths) {
        JsonObject advances = new JsonObject();
        new TreeMap<>(widths).forEach(advances::addProperty);
        JsonObject space = new JsonObject();
        space.addProperty("type", "space");
        space.add("advances", advances);
        return space;
    }

    private static JsonObject bitmap(String image, int height, int ascent, JsonArray characters) {
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", "smptags:" + image);
        provider.addProperty("height", height);
        provider.addProperty("ascent", ascent);
        provider.add("chars", characters);
        return provider;
    }

    private static void writeFont(ZipOutputStream zip, String name, JsonArray providers) throws IOException {
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        write(zip, "assets/smptags/font/" + name + ".json", font.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The width is the one in the game, which scales the images to the height of the tag. */
    private static Part read(Path file, int columns, int count, int height, char first)
            throws IOException, ConfigException {
        byte[] png = Files.readAllBytes(file);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        int rows = count < 1 || columns < 1 ? 0 : Math.ceilDiv(count, columns);
        if (image == null || rows == 0 || image.getWidth() % columns != 0 || image.getHeight() % rows != 0) {
            throw new ConfigException(file.getFileName() + " is not a grid of " + count + " images in rows of " + columns);
        }
        float scale = (float) height / (image.getHeight() / rows);
        return new Part(png, image, (int) (0.5 + image.getWidth() / columns * scale), count, columns, first);
    }

    private static JsonArray characters(Part part) {
        JsonArray rows = new JsonArray();
        for (int from = 0; from < part.count(); from += part.columns()) {
            StringBuilder row = new StringBuilder();
            for (int i = from; i < from + part.columns(); i++) {
                // The game skips the cells of this character.
                row.append(i < part.count() ? (char) (part.first() + i) : '\0');
            }
            rows.add(row.toString());
        }
        return rows;
    }

    private static Map<Integer, List<int[]>> frames(JsonObject json, List<Part> parts) throws ConfigException {
        Map<Integer, List<int[]>> frames = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            int tiles = Integer.parseInt(entry.getKey());
            List<int[]> moments = new ArrayList<>();
            for (JsonElement frame : entry.getValue().getAsJsonArray()) {
                JsonArray pieces = frame.getAsJsonArray();
                if (pieces.size() != tiles + 2) {
                    throw new ConfigException("a moment of " + tiles + " tiles has " + pieces.size() + " images");
                }
                int[] moment = new int[pieces.size()];
                for (int i = 0; i < moment.length; i++) {
                    moment[i] = pieces.get(i).getAsInt();
                    if (moment[i] < 0 || moment[i] >= partAt(i, moment.length, parts).count()) {
                        throw new ConfigException("there is no image " + moment[i]);
                    }
                }
                moments.add(moment);
            }
            if (moments.isEmpty()) {
                throw new ConfigException("there are no moments of " + tiles + " tiles");
            }
            frames.put(tiles, moments);
        }
        return frames;
    }

    private static Part partAt(int position, int length, List<Part> parts) {
        return parts.get(position == 0 ? 0 : position == length - 1 ? 2 : 1);
    }

    private static Map<Integer, List<String>> texts(Map<Integer, List<int[]>> frames, List<Part> parts, String id) {
        Map<Integer, List<String>> texts = new HashMap<>();
        frames.forEach((tiles, moments) -> texts.put(tiles, moments.stream().map(moment -> {
            StringBuilder text = new StringBuilder("<font:smptags:tags/" + id + ">");
            for (int i = 0; i < moment.length; i++) {
                text.append((char) (partAt(i, moment.length, parts).first() + moment[i]));
                text.append(i == moment.length - 1 ? CENTER : BACK);
            }
            return text.append("</font>").toString();
        }).toList()));
        return Map.copyOf(texts);
    }

    private static byte[] shader() throws IOException {
        try (InputStream shader = AnimationPack.class.getResourceAsStream("/pack/text.vsh")) {
            if (shader == null) {
                throw new IOException("The plugin jar is damaged");
            }
            return shader.readAllBytes();
        }
    }

    private static JsonObject packInfo() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "SMPTags");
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
