package dev.drimtim.smppets.config;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.jspecify.annotations.Nullable;

/** Reads values from YAML, failing with the full path of whatever is wrong. */
public final class Yaml {

    private Yaml() {
    }

    public static String path(ConfigurationSection section, String key) {
        String parent = section.getCurrentPath();
        return parent == null || parent.isEmpty() ? key : parent + "." + key;
    }

    public static ConfigurationSection section(ConfigurationSection parent, String key) throws ConfigException {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new ConfigException(path(parent, key) + " is missing or is not a section");
        }
        return section;
    }

    public static ConfigurationSection optionalSection(ConfigurationSection parent, String key)
            throws ConfigException {
        return parent.contains(key) ? section(parent, key) : new MemoryConfiguration();
    }

    public static String string(ConfigurationSection section, String key) throws ConfigException {
        String value = section.getString(key);
        if (value == null || value.isBlank()) {
            throw new ConfigException(path(section, key) + " is missing");
        }
        return value;
    }

    public static double decimal(ConfigurationSection section, String key, double fallback, double min, double max)
            throws ConfigException {
        Object raw = section.get(key);
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Number number) || number.doubleValue() < min || number.doubleValue() > max) {
            throw new ConfigException(path(section, key) + " must be a number from " + min + " to " + max);
        }
        return number.doubleValue();
    }

    public static int integer(ConfigurationSection section, String key, int fallback, int min, int max)
            throws ConfigException {
        Object raw = section.get(key);
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Integer number) || number < min || number > max) {
            throw new ConfigException(path(section, key) + " must be a whole number from " + min + " to " + max);
        }
        return number;
    }

    public static <E extends Enum<E>> E constant(Class<E> type, String value, String path) throws ConfigException {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new ConfigException(path + ": \"" + value + "\" is not valid. Use one of "
                    + List.of(type.getEnumConstants()).toString().toLowerCase(Locale.ROOT));
        }
    }

    public static NamespacedKey key(String value, String path) throws ConfigException {
        NamespacedKey key = NamespacedKey.fromString(value.toLowerCase(Locale.ROOT));
        if (key == null) {
            throw new ConfigException(path + ": \"" + value + "\" is not a valid key");
        }
        return key;
    }

    /** Identifiers end up in commands and in the database, so they stay simple. */
    public static String identifier(String value, String path) throws ConfigException {
        if (!value.matches("[a-z0-9_]{1,32}")) {
            throw new ConfigException(path + ": \"" + value + "\" must use only a-z, 0-9 and _");
        }
        return value;
    }

    public static List<Map<?, ?>> maps(ConfigurationSection section, String key) throws ConfigException {
        List<?> raw = section.getList(key);
        if (raw == null || raw.isEmpty() || !raw.stream().allMatch(Map.class::isInstance)) {
            throw new ConfigException(path(section, key) + " must be a list of entries");
        }
        return section.getMapList(key);
    }

    public static @Nullable String optional(ConfigurationSection section, String key) {
        String value = section.getString(key);
        return value == null || value.isBlank() ? null : value;
    }
}
