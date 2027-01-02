package dev.drimtim.smppets.config;

import dev.drimtim.smppets.pet.Follow;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/** An immutable snapshot of config.yml. Reloading replaces the whole snapshot. */
public record Settings(
        boolean summonOnJoin,
        boolean sneakToOpen,
        boolean redeemWholeStack,
        Follow follow,
        Set<String> disabledWorlds,
        int maxNameLength,
        List<String> blockedWords) {

    public static Settings from(ConfigurationSection config) throws ConfigException {
        ConfigurationSection follow = Yaml.optionalSection(config, "follow");
        double start = Yaml.decimal(follow, "start", 4, 1, 32);
        double hurry = Yaml.decimal(follow, "hurry", 9, 1, 64);
        double teleport = Yaml.decimal(follow, "teleport", 18, 1, 128);
        if (start >= hurry || hurry >= teleport) {
            throw new ConfigException("follow: start must be lower than hurry, and hurry lower than teleport");
        }
        return new Settings(
                config.getBoolean("summon-on-join", true),
                config.getBoolean("sneak-to-open"),
                config.getBoolean("redeem-whole-stack"),
                new Follow(start, hurry, teleport),
                Set.copyOf(config.getStringList("disabled-worlds")),
                Yaml.integer(config, "names.max-length", 24, 1, 64),
                config.getStringList("names.blocked-words").stream()
                        .map(word -> word.toLowerCase(Locale.ROOT))
                        .filter(word -> !word.isBlank())
                        .toList());
    }
}
