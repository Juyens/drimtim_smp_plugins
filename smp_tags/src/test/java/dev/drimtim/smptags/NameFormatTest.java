package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class NameFormatTest {

    private static final String TEMPLATE = "%np_switch_prefix%%player_name%%np_switch_suffix%";
    private static final String CONFIG = """
            switch-text:
              prefix:
                switch: "%np_equipped_nameplate%"
                default: "<gold>"
                case:
                  'halloween': "<gradient:#FF0000:#000000:%np_gradient_3%>"
              suffix:
                switch: "%np_equipped_nameplate%"
                case:
                  'halloween': "</gradient>"
              world:
                switch: "%player_world%"
                default: "somewhere"
            """;
    private static final Map<String, String> VALUES = Map.of(
            "%player_name%", "Alex", "%np_gradient_3%", "0.5", "%np_switch_world%", "Nether $1");

    @Test
    void usesTheColorOfTheTagBeingShown() throws InvalidConfigurationException {
        assertEquals("<gradient:#FF0000:#000000:0.5>Alex</gradient>", apply(TEMPLATE, "halloween"));
    }

    @Test
    void tagWithoutColorUsesTheDefault() throws InvalidConfigurationException {
        assertEquals("<gold>Alex", apply(TEMPLATE, "panda"));
    }

    @Test
    void leavesOtherSwitchesToCustomNameplates() throws InvalidConfigurationException {
        assertEquals("Nether $1", apply("%np_switch_world%", "panda"));
    }

    @Test
    void worksWithoutConfiguration() {
        assertEquals("Alex", NameFormat.EMPTY.apply("%player_name%", "panda", VALUES::get));
    }

    private static String apply(String template, String tag) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(CONFIG);
        return NameFormat.from(yaml).apply(template, tag, VALUES::get);
    }
}
