package dev.drimtim.smptags;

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
import net.momirealms.customnameplates.api.feature.nameplate.Nameplate;
import net.momirealms.customnameplates.api.helper.AdventureHelper;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Backgrounds and boxes for the menu. Like the tags, they are characters of a font, drawn
 * before the text and followed by a negative space that brings the text back over them.
 */
final class Decorations {

    static final String EQUIPPED = "smptags_equipped";
    static final String LOCKED = "smptags_locked";

    private static final String BOX_LEFT = "smptags_box_left";
    private static final String BOX_MIDDLE = "smptags_box_middle";
    private static final String BOX_RIGHT = "smptags_box_right";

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
        for (String image : List.of(EQUIPPED, LOCKED, BOX_LEFT, BOX_MIDDLE, BOX_RIGHT)) {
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
        ConfiguredCharacter background = character(image);
        if (background == null) {
            return label;
        }
        int start = (int) width(label) / 2 - ((int) background.advance() - 1) / 2;
        return Component.textOfChildren(
                glyphs(OffsetFont.createOffsets(start)
                        + background.character()
                        + OffsetFont.createOffsets(-start - background.advance()), NamedTextColor.WHITE),
                label);
    }

    /** Draws a box around a text. */
    static Component boxed(Component text, TextColor border) {
        ConfiguredCharacter left = character(BOX_LEFT);
        ConfiguredCharacter middle = character(BOX_MIDDLE);
        ConfiguredCharacter right = character(BOX_RIGHT);
        if (left == null || middle == null || right == null) {
            return text;
        }
        // A box stretches just like a tag.
        Nameplate box = Nameplate.builder()
                .id("smptags_box")
                .displayName("")
                .minWidth(0)
                .left(left)
                .middle(middle)
                .right(right)
                .build();
        float width = width(text);
        return Component.textOfChildren(
                glyphs(box.createImagePrefix(width, 0, 0), border),
                text,
                glyphs(box.createImageSuffix(width, 0, 0), border));
    }

    private static float width(Component text) {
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
