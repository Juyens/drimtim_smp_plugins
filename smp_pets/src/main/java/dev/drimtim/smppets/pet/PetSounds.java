package dev.drimtim.smppets.pet;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import net.kyori.adventure.sound.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * What a pet sounds like.
 *
 * @param ambient now and then, while it is out
 * @param hurt when someone hits it
 */
public record PetSounds(@Nullable Sound ambient, @Nullable Sound hurt) {

    static PetSounds from(ConfigurationSection section) throws ConfigException {
        float volume = (float) Yaml.decimal(section, "volume", 0.5, 0, 4);
        float pitch = (float) Yaml.decimal(section, "pitch", 1, 0.5, 2);
        return new PetSounds(sound(section, "ambient", volume, pitch), sound(section, "hurt", volume, pitch));
    }

    private static @Nullable Sound sound(ConfigurationSection section, String key, float volume, float pitch)
            throws ConfigException {
        String name = Yaml.optional(section, key);
        return name == null
                ? null
                : Sound.sound(Yaml.key(name, Yaml.path(section, key)), Sound.Source.NEUTRAL, volume, pitch);
    }
}
