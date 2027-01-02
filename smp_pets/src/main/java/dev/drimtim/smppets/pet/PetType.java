package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.ability.Ability;
import dev.drimtim.smppets.ability.Effects;
import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import dev.drimtim.smppets.fragment.Cost;
import dev.drimtim.smppets.item.ItemSpec;
import dev.drimtim.smppets.model.Look;
import dev.drimtim.smppets.model.MountMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * A pet from the pets folder. Name and lore are MiniMessage.
 *
 * @param levels what each level above the first costs, in order
 * @param ambient heard now and then, or null to be silent
 * @param nameColor of its name over the pet, unless the name has colors of its own
 * @param frame around its name, or null for the one with its id
 * @param nameHeight blocks between the ground and the name, or null to follow the model
 */
public record PetType(
        String id,
        String name,
        List<String> lore,
        ItemSpec icon,
        Look look,
        @Nullable TextColor nameColor,
        @Nullable String frame,
        @Nullable Double nameHeight,
        double speed,
        MountMode mount,
        Cost unlock,
        List<Cost> levels,
        Map<String, PetSkin> skins,
        List<Ability> abilities,
        @Nullable Sound ambient) {

    private static final float AMBIENT_VOLUME = 0.4F;

    private static final Set<String> OPTIONS = Set.of("name", "lore", "icon", "model", "texture", "scale",
            "name-height", "name-color", "frame", "speed", "mount", "unlock", "levels", "skins", "abilities", "ambient-sound");

    public static PetType read(String id, ConfigurationSection section, Set<String> fragments, Effects effects)
            throws ConfigException {
        for (String key : section.getKeys(false)) {
            if (!OPTIONS.contains(key)) {
                throw new ConfigException(key + " is not an option of pets");
            }
        }
        ItemSpec icon = ItemSpec.from(Yaml.section(section, "icon"));
        return new PetType(
                Yaml.identifier(id, "file name"),
                Yaml.string(section, "name"),
                List.copyOf(section.getStringList("lore")),
                icon,
                new Look(
                        Yaml.string(section, "model"),
                        Yaml.optional(section, "texture"),
                        Yaml.decimal(section, "scale", 1, 0.1, 10)),
                nameColor(section),
                Yaml.optional(section, "frame"),
                section.contains("name-height") ? Yaml.decimal(section, "name-height", 1, 0, 20) : null,
                Yaml.decimal(section, "speed", 1, 0.1, 5),
                section.contains("mount")
                        ? Yaml.constant(MountMode.class, Yaml.string(section, "mount"), "mount")
                        : MountMode.NONE,
                Cost.from(Yaml.optionalSection(section, "unlock"), fragments),
                levels(Yaml.optionalSection(section, "levels"), fragments),
                skins(Yaml.optionalSection(section, "skins"), fragments, icon),
                Ability.readAll(Yaml.optionalSection(section, "abilities"), effects),
                ambient(section));
    }

    private static @Nullable TextColor nameColor(ConfigurationSection section) throws ConfigException {
        String value = Yaml.optional(section, "name-color");
        if (value == null) {
            return null;
        }
        TextColor color = value.startsWith("#") ? TextColor.fromHexString(value) : NamedTextColor.NAMES.value(value);
        if (color == null) {
            throw new ConfigException("name-color: \"" + value + "\" is not a color. Use a name or \"#RRGGBB\"");
        }
        return color;
    }

    private static @Nullable Sound ambient(ConfigurationSection section) throws ConfigException {
        String name = Yaml.optional(section, "ambient-sound");
        return name == null
                ? null
                : Sound.sound(Yaml.key(name, "ambient-sound"), Sound.Source.NEUTRAL, AMBIENT_VOLUME, 1);
    }

    private static List<Cost> levels(ConfigurationSection section, Set<String> fragments) throws ConfigException {
        List<Cost> levels = new ArrayList<>();
        if (section.contains("max")) {
            int max = Yaml.integer(section, "max", 1, 2, 100);
            for (int level = 2; level <= max; level++) {
                levels.add(Cost.forLevel(Yaml.section(section, "cost"), fragments, level));
            }
            return List.copyOf(levels);
        }
        int count = section.getKeys(false).size();
        for (int level = 2; level <= count + 1; level++) {
            String key = Integer.toString(level);
            if (!section.contains(key)) {
                throw new ConfigException("levels must go 2, 3, 4... without gaps, and " + level + " is missing");
            }
            levels.add(Cost.from(Yaml.section(section, key), fragments));
        }
        return List.copyOf(levels);
    }

    private static Map<String, PetSkin> skins(
            ConfigurationSection root, Set<String> fragments, ItemSpec fallback) throws ConfigException {
        Map<String, PetSkin> skins = new LinkedHashMap<>();
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = Yaml.section(root, id);
            String model = Yaml.optional(section, "model");
            String texture = Yaml.optional(section, "texture");
            if (model == null && texture == null) {
                throw new ConfigException(Yaml.path(root, id) + " needs a model or a texture");
            }
            skins.put(Yaml.identifier(id, Yaml.path(root, id)), new PetSkin(
                    id,
                    Yaml.string(section, "name"),
                    model,
                    texture,
                    Yaml.optional(section, "permission"),
                    Cost.from(Yaml.optionalSection(section, "cost"), fragments),
                    section.contains("icon") ? ItemSpec.from(Yaml.section(section, "icon")) : fallback));
        }
        return Collections.unmodifiableMap(skins);
    }

    public int maxLevel() {
        return levels.size() + 1;
    }

    /** What going from {@code level} to the next one costs, or null at the maximum. */
    public @Nullable Cost nextLevelCost(int level) {
        return level >= maxLevel() ? null : levels.get(Math.max(level, 1) - 1);
    }

    /** The look with a skin on, or the normal one if that skin no longer exists. */
    public Look look(@Nullable String skinId) {
        PetSkin skin = skinId == null ? null : skins.get(skinId);
        if (skin == null) {
            return look;
        }
        return skin.model() == null
                ? new Look(look.model(), skin.texture(), look.scale())
                : new Look(skin.model(), skin.texture(), look.scale());
    }
}
