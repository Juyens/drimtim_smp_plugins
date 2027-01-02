package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * One ability of a pet, as written in its file.
 *
 * @param command without the slash, for the trigger {@link Trigger#COMMAND}
 */
public record Ability(
        String id,
        Description description,
        Set<Trigger> triggers,
        int minLevel,
        Expression chance,
        Expression cooldown,
        Expression condition,
        Set<String> disabledWorlds,
        @Nullable String command,
        List<Step> steps) {

    /** One effect of the list, after the waits before it. */
    public record Step(Effect effect, Target target, Expression radius, int delayTicks) {
    }

    private static final Set<String> OPTIONS = Set.of(
            "description", "trigger", "min-level", "chance", "cooldown", "condition", "disabled-worlds", "command",
            "effects");

    private static final int MAX_DELAY_TICKS = 20 * 60;

    public static List<Ability> readAll(ConfigurationSection root, Effects effects) throws ConfigException {
        List<Ability> abilities = new ArrayList<>();
        for (String id : root.getKeys(false)) {
            abilities.add(read(Yaml.identifier(id, Yaml.path(root, id)), Yaml.section(root, id), effects));
        }
        return List.copyOf(abilities);
    }

    private static Ability read(String id, ConfigurationSection section, Effects effects) throws ConfigException {
        for (String key : section.getKeys(false)) {
            if (!OPTIONS.contains(key)) {
                throw new ConfigException(Yaml.path(section, key) + " is not an option of abilities");
            }
        }
        Set<Trigger> triggers = triggers(section);
        return new Ability(
                id,
                Description.parse(Yaml.string(section, "description"), Yaml.path(section, "description")),
                triggers,
                Yaml.integer(section, "min-level", 1, 1, 1000),
                formula(section, "chance", 100),
                formula(section, "cooldown", 0),
                formula(section, "condition", 1),
                Set.copyOf(section.getStringList("disabled-worlds")),
                command(section, triggers),
                steps(section, triggers, effects));
    }

    private static Set<Trigger> triggers(ConfigurationSection section) throws ConfigException {
        List<String> names = section.isList("trigger")
                ? section.getStringList("trigger")
                : List.of(Yaml.string(section, "trigger"));
        Set<Trigger> triggers = EnumSet.noneOf(Trigger.class);
        for (String name : names) {
            triggers.add(Yaml.constant(Trigger.class, name, Yaml.path(section, "trigger")));
        }
        if (triggers.isEmpty()) {
            throw new ConfigException(Yaml.path(section, "trigger") + " is missing");
        }
        if (triggers.contains(Trigger.PASSIVE) && triggers.size() > 1) {
            throw new ConfigException(Yaml.path(section, "trigger") + ": passive can't be mixed with other triggers");
        }
        return triggers;
    }

    /** What the owner has to write, for the trigger of the same name. */
    private static @Nullable String command(ConfigurationSection section, Set<Trigger> triggers)
            throws ConfigException {
        if (!triggers.contains(Trigger.COMMAND)) {
            return null;
        }
        String command = Yaml.string(section, "command").toLowerCase(Locale.ROOT);
        return command.startsWith("/") ? command.substring(1) : command;
    }

    private static Expression formula(ConfigurationSection section, String key, double fallback)
            throws ConfigException {
        String text = Yaml.optional(section, key);
        if (text == null) {
            return Expression.constant(fallback);
        }
        try {
            return Expression.parse(text, EffectContext.VARIABLES);
        } catch (ConfigException e) {
            throw new ConfigException(Yaml.path(section, key) + ": " + e.getMessage());
        }
    }

    private static List<Step> steps(ConfigurationSection section, Set<Trigger> triggers, Effects effects) throws ConfigException {
        List<Step> steps = new ArrayList<>();
        int delay = 0;
        int index = 0;
        for (Map<?, ?> entry : Yaml.maps(section, "effects")) {
            index++;
            EffectConfig config = new EffectConfig(entry, Yaml.path(section, "effects") + "[" + index + "]", triggers);
            String type = config.string("type");
            if (type.equals("wait")) {
                delay += waitTicks(config);
            } else {
                steps.add(step(config, type, triggers, delay, effects));
            }
            config.rejectUnknown();
        }
        return List.copyOf(steps);
    }

    private static int waitTicks(EffectConfig config) throws ConfigException {
        try {
            int ticks = Integer.parseInt(config.string("ticks"));
            if (ticks >= 1 && ticks <= MAX_DELAY_TICKS && !config.isPassive()) {
                return ticks;
            }
        } catch (NumberFormatException e) {
            // Reported below, like any other value that makes no sense.
        }
        throw new ConfigException(config.path("ticks") + " must be a whole number from 1 to " + MAX_DELAY_TICKS
                + ", and passive abilities can't wait");
    }

    private static Step step(EffectConfig config, String type, Set<Trigger> triggers, int delay, Effects effects)
            throws ConfigException {
        Effect effect = effects.create(type, config);
        if (delay > 0 && config.isImmediate()) {
            throw new ConfigException(config.path("type") + ": " + type + " can't go after a wait, it is too late by then");
        }
        Target target = config.constant("target", Target.class, Target.OWNER);
        if (target == Target.OTHER && !triggers.stream().allMatch(Trigger::hasOther)) {
            throw new ConfigException(config.path("target") + ": other needs a trigger with someone else in it");
        }
        boolean nearby = target == Target.NEARBY_MOBS || target == Target.NEARBY_PLAYERS;
        if (nearby && triggers.contains(Trigger.PASSIVE)) {
            throw new ConfigException(config.path("target") + ": passive abilities only reach the owner");
        }
        return new Step(effect, target, nearby ? config.formula("radius", 5) : Expression.constant(0), delay);
    }
}
