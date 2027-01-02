package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.Keyed;
import org.jspecify.annotations.Nullable;

/** One entry of an effects list. Remembers what was read, to report options that do nothing. */
public final class EffectConfig {

    private final Map<?, ?> values;
    private final String path;
    private final Set<Trigger> triggers;
    private final Set<String> read = new HashSet<>();

    EffectConfig(Map<?, ?> values, String path, Set<Trigger> triggers) {
        this.values = values;
        this.path = path;
        this.triggers = triggers;
    }

    public String path(String key) {
        return path + "." + key;
    }

    public @Nullable String optional(String key) {
        read.add(key);
        Object value = values.get(key);
        return value == null ? null : String.valueOf(value);
    }

    public String string(String key) throws ConfigException {
        String value = optional(key);
        if (value == null || value.isBlank()) {
            throw new ConfigException(path(key) + " is missing");
        }
        return value;
    }

    public String string(String key, String fallback) {
        String value = optional(key);
        return value == null ? fallback : value;
    }

    public boolean flag(String key, boolean fallback) throws ConfigException {
        String value = optional(key);
        if (value == null) {
            return fallback;
        }
        if (!value.equals("true") && !value.equals("false")) {
            throw new ConfigException(path(key) + " must be true or false");
        }
        return value.equals("true");
    }

    public Expression formula(String key) throws ConfigException {
        return parse(key, string(key));
    }

    public Expression formula(String key, double fallback) throws ConfigException {
        String value = optional(key);
        return value == null ? Expression.constant(fallback) : parse(key, value);
    }

    private Expression parse(String key, String value) throws ConfigException {
        try {
            return Expression.parse(value, EffectContext.VARIABLES);
        } catch (ConfigException e) {
            throw new ConfigException(path(key) + ": " + e.getMessage());
        }
    }

    public <E extends Enum<E>> E constant(String key, Class<E> type, E fallback) throws ConfigException {
        String value = optional(key);
        return value == null ? fallback : Yaml.constant(type, value, path(key));
    }

    /** Looks up something of the game, such as a potion effect or a particle. */
    public <T extends Keyed> T registered(String key, RegistryKey<T> registry) throws ConfigException {
        String value = string(key);
        T found = RegistryAccess.registryAccess().getRegistry(registry).get(Yaml.key(value, path(key)));
        if (found == null) {
            throw new ConfigException(path(key) + ": Minecraft has no \"" + value + "\"");
        }
        return found;
    }

    /** For effects that change the hit itself, which only some triggers have. */
    public void requireDamage(String effect) throws ConfigException {
        for (Trigger trigger : triggers) {
            if (!trigger.hasDamage()) {
                throw new ConfigException(path + ": " + effect + " needs a trigger with damage");
            }
        }
    }

    public boolean isPassive() {
        return triggers.contains(Trigger.PASSIVE);
    }

    void rejectUnknown() throws ConfigException {
        for (Object key : values.keySet()) {
            if (!read.contains(String.valueOf(key))) {
                throw new ConfigException(path(String.valueOf(key)) + " is not an option of this effect");
            }
        }
    }
}
