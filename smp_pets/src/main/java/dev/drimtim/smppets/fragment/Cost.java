package dev.drimtim.smppets.fragment;

import dev.drimtim.smppets.ability.Expression;
import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/** How many fragments of each type something takes. */
public record Cost(Map<String, Integer> amounts) {

    public static final Cost FREE = new Cost(Map.of());

    public Cost {
        amounts = Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
    }

    public static Cost from(ConfigurationSection section, Set<String> fragments) throws ConfigException {
        Map<String, Integer> amounts = new LinkedHashMap<>();
        for (String fragment : section.getKeys(false)) {
            if (!fragments.contains(fragment)) {
                throw new ConfigException(Yaml.path(section, fragment) + ": fragments.yml has no such fragment");
            }
            amounts.put(fragment, Yaml.integer(section, fragment, 1, 1, 1_000_000));
        }
        return new Cost(amounts);
    }

    /** Reads amounts written as formulas of the level, such as {@code 5 + level * 2}. */
    public static Cost forLevel(ConfigurationSection section, Set<String> fragments, int level)
            throws ConfigException {
        Map<String, Integer> amounts = new LinkedHashMap<>();
        for (String fragment : section.getKeys(false)) {
            if (!fragments.contains(fragment)) {
                throw new ConfigException(Yaml.path(section, fragment) + ": fragments.yml has no such fragment");
            }
            try {
                double amount = Expression.parse(Yaml.string(section, fragment), Set.of("level"))
                        .evaluate(name -> level);
                amounts.put(fragment, (int) Math.clamp(Math.round(amount), 1L, 1_000_000L));
            } catch (ConfigException e) {
                throw new ConfigException(Yaml.path(section, fragment) + ": " + e.getMessage());
            }
        }
        return new Cost(amounts);
    }

    public boolean isFree() {
        return amounts.isEmpty();
    }

    public boolean isCoveredBy(Map<String, Integer> balance) {
        return amounts.entrySet().stream()
                .allMatch(entry -> balance.getOrDefault(entry.getKey(), 0) >= entry.getValue());
    }
}
