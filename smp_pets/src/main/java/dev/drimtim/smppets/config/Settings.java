package dev.drimtim.smppets.config;

import dev.drimtim.smppets.pet.Follow;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.kyori.adventure.sound.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/** An immutable snapshot of config.yml. Reloading replaces the whole snapshot. */
public record Settings(
        boolean summonOnJoin,
        boolean sneakToOpen,
        boolean redeemWholeStack,
        boolean unlockPermissions,
        boolean petPermissions,
        boolean hideLockedSkins,
        boolean frames,
        @Nullable Sound menuSound,
        @Nullable Sound petSound,
        Follow follow,
        Set<String> disabledWorlds,
        int maxNameLength,
        List<String> blockedWords) {

    public static Settings from(ConfigurationSection config) throws ConfigException {
        ConfigurationSection follow = Yaml.optionalSection(config, "follow");
        double start = Yaml.decimal(follow, "start", 3, 1, 32);
        double hurry = Yaml.decimal(follow, "hurry", 6, 1, 64);
        double teleport = Yaml.decimal(follow, "teleport", 15, 1, 128);
        if (start >= hurry || hurry >= teleport) {
            throw new ConfigException("follow: start must be lower than hurry, and hurry lower than teleport");
        }
        return new Settings(
                config.getBoolean("summon-on-join", true),
                config.getBoolean("sneak-to-open"),
                config.getBoolean("redeem-whole-stack"),
                config.getBoolean("unlock-permissions"),
                config.getBoolean("pet-permissions"),
                config.getBoolean("hide-locked-skins"),
                config.getBoolean("name-frames"),
                sound(config, "sounds.menu-click"),
                sound(config, "sounds.pet-click"),
                new Follow(start, hurry, teleport),
                Set.copyOf(config.getStringList("disabled-worlds")),
                Yaml.integer(config, "names.max-length", 24, 1, 64),
                config.getStringList("names.blocked-words").stream()
                        .map(word -> word.toLowerCase(Locale.ROOT))
                        .filter(word -> !word.isBlank())
                        .toList());
    }

    private static @Nullable Sound sound(ConfigurationSection config, String path) throws ConfigException {
        String name = Yaml.optional(config, path);
        return name == null ? null : Sound.sound(Yaml.key(name, path), Sound.Source.MASTER, 1, 1);
    }
}
