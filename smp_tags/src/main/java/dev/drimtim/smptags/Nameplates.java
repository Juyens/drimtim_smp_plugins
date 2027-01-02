package dev.drimtim.smptags;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.momirealms.customnameplates.api.CNPlayer;
import net.momirealms.customnameplates.api.CustomNameplates;
import net.momirealms.customnameplates.api.feature.OffsetFont;
import net.momirealms.customnameplates.api.feature.nameplate.Nameplate;
import net.momirealms.customnameplates.api.helper.AdventureHelper;
import net.momirealms.customnameplates.api.placeholder.Placeholder;
import net.momirealms.customnameplates.api.placeholder.PlayerPlaceholder;
import net.momirealms.customnameplates.api.placeholder.SharedPlaceholder;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/** Everything this plugin asks of CustomNameplates, which calls the tags nameplates. */
final class Nameplates {

    private static final String NONE = "none";
    private static final String PERMISSION = "nameplates.equip.";
    private static final String TAG_TEXT = "%np_tag-text%";
    private static final String PLACEHOLDERS_FILE = "configs/custom-placeholders.yml";

    private final Path dataFolder;
    private final Logger logger;
    private NameFormat format = NameFormat.EMPTY;
    private @Nullable FileTime formatRead;

    /** @param dataFolder CustomNameplates' folder */
    Nameplates(Path dataFolder, Logger logger) {
        this.dataFolder = dataFolder;
        this.logger = logger;
    }

    static String permission(String tag) {
        return PERMISSION + tag;
    }

    Collection<Nameplate> all() {
        return CustomNameplates.getInstance().getNameplateManager().nameplates();
    }

    @Nullable Nameplate find(String tag) {
        return CustomNameplates.getInstance().getNameplateManager().nameplateById(tag);
    }

    static String nameOf(Nameplate nameplate) {
        return AdventureHelper.stripTags(nameplate.displayName());
    }

    /** CustomNameplates reads players from its database, which takes a moment after they join. */
    boolean isReady(Player player) {
        CNPlayer user = user(player);
        return user != null && user.isLoaded();
    }

    boolean isEquipped(Player player, String tag) {
        CNPlayer user = user(player);
        return user != null && tag.equals(user.nameplateData());
    }

    boolean hasEquipped(Player player) {
        CNPlayer user = user(player);
        return user != null && user.nameplateData() != null && !user.nameplateData().equals(NONE);
    }

    void equip(Player player, String tag) {
        CNPlayer user = user(player);
        if (user != null && user.setNameplateData(tag)) {
            user.save();
        }
    }

    void unequip(Player player) {
        equip(player, NONE);
    }

    /** @param width how wide the text is */
    record Preview(Component text, float width) {}

    /**
     * Draws a tag around the player's name, the way it looks over their head.
     *
     * @param animation how it moves, or null for an image that doesn't
     */
    Preview preview(Player player, Nameplate nameplate, @Nullable Animation animation) {
        CustomNameplates plugin = CustomNameplates.getInstance();
        CNPlayer user = user(player);
        String name = user == null
                ? player.getName()
                : format().apply(
                        plugin.getNameplateManager().playerNameTag(), nameplate.id(), placeholder -> value(user, placeholder));
        if (AdventureHelper.legacySupport) {
            name = AdventureHelper.legacyToMiniMessage(name);
        }
        float width = plugin.getAdvanceManager().getLineAdvance(name);
        // The image is drawn first and the name goes back over it. Buttons add a shadow that
        // the tag doesn't have over a head, and it makes dark names impossible to read.
        MenuAnimation.Place moving = animation == null || animation.menu() == null
                ? null
                : animation.menu().around(Math.round(width));
        if (moving != null) {
            return new Preview(MiniMessage.miniMessage().deserialize("<shadow:#00000000>" + moving.image()
                    + AdventureHelper.surroundWithNameplatesFont(OffsetFont.createOffsets(-moving.back()))
                    + "<white>" + name + "</white>"
                    + AdventureHelper.surroundWithNameplatesFont(OffsetFont.createOffsets(moving.forward()))
                    + "</shadow>"), moving.width());
        }
        Component still = MiniMessage.miniMessage().deserialize("<shadow:#00000000><white>"
                + AdventureHelper.surroundWithNameplatesFont(nameplate.createImagePrefix(width, 0, 0))
                + "</white><white>" + name + "</white>"
                + AdventureHelper.surroundWithNameplatesFont(nameplate.createImageSuffix(width, 0, 0))
                + "</shadow>");
        return new Preview(still, Decorations.width(still));
    }

    /** What goes behind the name of a player in this moment, or nothing if they wear no tag. */
    String worn(UUID player, Map<String, Animation> animations, int tick) {
        CustomNameplates plugin = CustomNameplates.getInstance();
        CNPlayer user = plugin.getPlayer(player);
        String tag = user == null ? null : user.currentNameplate();
        if (NONE.equals(tag)) {
            tag = plugin.getNameplateManager().defaultNameplateId();
        }
        Nameplate nameplate = tag == null ? null : find(tag);
        if (nameplate == null) {
            return "";
        }
        float width = plugin.getAdvanceManager().getLineAdvance(value(user, TAG_TEXT));
        Animation animation = animations.get(tag);
        String moving = animation == null ? null : animation.at(tick, width);
        return moving == null
                ? AdventureHelper.surroundWithNameplatesFont(nameplate.createImage(width, 0, 0))
                : moving;
    }

    private static @Nullable CNPlayer user(Player player) {
        return CustomNameplates.getInstance().getPlayer(player.getUniqueId());
    }

    private static String value(CNPlayer user, String id) {
        Placeholder placeholder = CustomNameplates.getInstance().getPlaceholderManager().getPlaceholder(id);
        return switch (placeholder) {
            case PlayerPlaceholder own -> user.getCachedPlayerValue(own);
            case SharedPlaceholder shared -> user.getCachedSharedValue(shared);
            default -> "";
        };
    }

    /** Reads the colors again when the file changes, so reloading CustomNameplates is enough. */
    private NameFormat format() {
        Path file = dataFolder.resolve(PLACEHOLDERS_FILE);
        try {
            FileTime modified = Files.getLastModifiedTime(file);
            if (!modified.equals(formatRead)) {
                // Kept even if reading fails, so a broken file is only reported once.
                formatRead = modified;
                YamlConfiguration yaml = new YamlConfiguration();
                try (Reader reader = Files.newBufferedReader(file)) {
                    yaml.load(reader);
                }
                format = NameFormat.from(yaml);
            }
        } catch (IOException | InvalidConfigurationException e) {
            logger.warn("Could not read {}, so the tags in the menu may lack their color", file, e);
        }
        return format;
    }
}
