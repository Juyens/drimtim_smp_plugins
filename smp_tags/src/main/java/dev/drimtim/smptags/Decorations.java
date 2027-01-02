package dev.drimtim.smptags;

import io.papermc.paper.registry.data.dialog.body.DialogBody;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.momirealms.customnameplates.api.CustomNameplates;
import net.momirealms.customnameplates.api.feature.ConfiguredCharacter;
import net.momirealms.customnameplates.api.feature.OffsetFont;
import net.momirealms.customnameplates.api.feature.image.Image;
import net.momirealms.customnameplates.api.helper.AdventureHelper;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Backgrounds and bars for the menu. Like the tags, they are characters of a font, drawn
 * before the text and followed by a negative space that brings the text back over them.
 */
final class Decorations {

    static final String EQUIPPED = "smptags_equipped";
    static final String LOCKED = "smptags_locked";
    static final String EMPTY = "smptags_empty";
    /** Its border takes the color it is drawn with. */
    static final String BUTTON = "smptags_button";

    private static final String BAR_LEFT = "smptags_bar_left";
    private static final String BAR_RIGHT = "smptags_bar_right";
    /** The images of the bar are made for this width. */
    private static final int BAR_WIDTH = 220;
    /** What the game leaves between the frame and the text. */
    private static final int MARGIN = 4;

    private Decorations() {
    }

    /**
     * Copies the images CustomNameplates doesn't have yet, so that it puts them in its
     * resource pack. Its folder is left alone until it exists, or it would skip its own images.
     */
    static void install(Plugin plugin, Path nameplatesFolder) {
        Path folder = nameplatesFolder.resolve("contents/images");
        if (Files.notExists(folder)) {
            plugin.getSLF4JLogger().warn("CustomNameplates has no images yet. Restart once more to get the menu's");
            return;
        }
        for (String image : List.of(EQUIPPED, LOCKED, EMPTY, BUTTON, BAR_LEFT, BAR_RIGHT)) {
            for (String extension : List.of(".png", ".yml")) {
                Path file = folder.resolve(image + extension);
                if (Files.exists(file)) {
                    continue;
                }
                try (InputStream bundled = plugin.getResource("images/" + image + extension)) {
                    if (bundled == null) {
                        throw new IOException("It is missing from the jar");
                    }
                    Files.copy(bundled, file);
                } catch (IOException e) {
                    plugin.getSLF4JLogger().error("Could not create {}", file, e);
                }
            }
        }
    }

    /** Puts an image behind the label of a button. Both share their center. */
    static Component onBackground(Component label, String image) {
        return onBackground(label, image, NamedTextColor.WHITE);
    }

    /** @param width how wide the label is, when it has letters that CustomNameplates doesn't know */
    static Component onBackground(Component label, float width, String image) {
        return onBackground(label, width, image, NamedTextColor.WHITE);
    }

    static Component onBackground(Component label, String image, TextColor color) {
        return onBackground(label, width(label), image, color);
    }

    private static Component onBackground(Component label, float width, String image, TextColor color) {
        ConfiguredCharacter background = character(image);
        if (background == null) {
            return label;
        }
        int start = (int) width / 2 - ((int) background.advance() - 1) / 2;
        return Component.textOfChildren(
                glyphs(OffsetFont.createOffsets(start)
                        + background.character()
                        + OffsetFont.createOffsets(-start - background.advance()), color),
                label);
    }

    /**
     * A bar with a text in the middle, as part of a dialog.
     *
     * <p>When clicked, the game frames it in white, under the text. The bar is opaque and one
     * pixel larger than that frame, so it can't be seen. Only its top border is right over the
     * frame, since the game cuts what goes above the first line. The game wraps a line as
     * soon as it gets too wide, even if a negative space follows, and only its first character
     * may go past the limit. That is why one image reaches the right end, and its width is fixed.
     */
    static DialogBody bar(Component text, TextColor border) {
        ConfiguredCharacter left = character(BAR_LEFT);
        ConfiguredCharacter right = character(BAR_RIGHT);
        if (left == null || right == null) {
            return DialogBody.plainMessage(text, BAR_WIDTH);
        }
        // Positions are relative to where the game starts the line.
        int edge = -MARGIN - 1;
        int width = (int) width(text);
        int start = (BAR_WIDTH - width) / 2 - MARGIN;
        // The game centers the line, so it has to end where the margin starts.
        int end = BAR_WIDTH - 2 * MARGIN;
        return DialogBody.plainMessage(
                Component.textOfChildren(
                        glyphs(right.character()
                                + OffsetFont.createOffsets(edge - right.advance())
                                + left.character()
                                + OffsetFont.createOffsets(start - edge - left.advance()), border),
                        text,
                        glyphs(OffsetFont.createOffsets(end - start - width), border)),
                BAR_WIDTH);
    }

    static float width(Component text) {
        return CustomNameplates.getInstance().getAdvanceManager()
                .getLineAdvance(MiniMessage.miniMessage().serialize(text));
    }

    private static Component glyphs(String characters, TextColor color) {
        return MiniMessage.miniMessage().deserialize(AdventureHelper.surroundWithNameplatesFont(characters))
                .color(color)
                .shadowColor(ShadowColor.none());
    }

    private static @Nullable ConfiguredCharacter character(String id) {
        Image image = CustomNameplates.getInstance().getImageManager().imageById(id);
        return image == null ? null : image.character();
    }
}
