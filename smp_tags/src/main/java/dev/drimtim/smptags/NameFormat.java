package dev.drimtim.smptags;

import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Writes a player's name the way it looks with a tag they are not wearing.
 *
 * <p>CustomNameplates picks the color of the name with switch texts that depend on the
 * equipped tag. This answers those itself for the tag being shown, and leaves every other
 * placeholder to CustomNameplates.
 */
final class NameFormat {

    static final NameFormat EMPTY = new NameFormat(Map.of());

    private static final String EQUIPPED = "%np_equipped_nameplate%";
    private static final Pattern PLACEHOLDER = Pattern.compile("%[^%\\s]+%");

    private record Switch(Map<String, String> cases, String fallback) {
    }

    private final Map<String, Switch> switches;

    private NameFormat(Map<String, Switch> switches) {
        this.switches = switches;
    }

    /** @param config CustomNameplates' custom-placeholders.yml */
    static NameFormat from(ConfigurationSection config) {
        Map<String, Switch> switches = new HashMap<>();
        ConfigurationSection texts = config.getConfigurationSection("switch-text");
        if (texts != null) {
            for (String id : texts.getKeys(false)) {
                ConfigurationSection text = texts.getConfigurationSection(id);
                if (text == null || !EQUIPPED.equals(text.getString("switch"))) {
                    continue;
                }
                Map<String, String> cases = new HashMap<>();
                ConfigurationSection values = text.getConfigurationSection("case");
                if (values != null) {
                    values.getKeys(false).forEach(tag -> cases.put(tag, values.getString(tag, "")));
                }
                switches.put("%np_switch_" + id + "%", new Switch(cases, text.getString("default", "")));
            }
        }
        return new NameFormat(switches);
    }

    /**
     * @param template the name as CustomNameplates has it configured
     * @param placeholders gives the value of any other placeholder
     */
    String apply(String template, String tag, UnaryOperator<String> placeholders) {
        String text = replace(template, placeholder -> {
            Switch choice = switches.get(placeholder);
            return choice == null ? placeholder : choice.cases().getOrDefault(tag, choice.fallback());
        });
        return replace(text, placeholders);
    }

    private static String replace(String text, UnaryOperator<String> values) {
        return PLACEHOLDER.matcher(text).replaceAll(match -> Matcher.quoteReplacement(values.apply(match.group())));
    }
}
