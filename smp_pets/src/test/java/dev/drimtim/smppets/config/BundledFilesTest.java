package dev.drimtim.smppets.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class BundledFilesTest {

    private static YamlConfiguration load(String name) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        InputStream resource = BundledFilesTest.class.getClassLoader().getResourceAsStream(name);
        assert resource != null;
        try (InputStreamReader reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            yaml.load(reader);
        }
        return yaml;
    }

    @Test
    void settingsAreValid() {
        assertDoesNotThrow(() -> Settings.from(load("config.yml")));
    }

    @Test
    void followDistancesMustGrow() throws Exception {
        YamlConfiguration yaml = load("config.yml");
        yaml.set("follow.hurry", 2);
        assertThrows(ConfigException.class, () -> Settings.from(yaml));
    }

    @Test
    void everyMessageExistsAndNoneIsLeftOver() throws Exception {
        YamlConfiguration yaml = load("messages.yml");
        Messages.from(yaml, yaml);
        Set<String> unused = new HashSet<>(yaml.getKeys(true));
        unused.removeIf(yaml::isConfigurationSection);
        unused.remove("prefix");
        for (MessageKey key : MessageKey.values()) {
            unused.remove(key.path());
        }
        assertEquals(Set.of(), unused);
    }

    @Test
    void helpKeepsItsBracketsAndClicks() throws Exception {
        YamlConfiguration yaml = load("messages.yml");
        Messages messages = Messages.from(yaml, yaml);
        String shown = PlainTextComponentSerializer.plainText().serialize(messages.get(MessageKey.HELP_ADMIN));
        assertTrue(shown.contains("/pet fragments give <player> <type> <amount> - "), shown);
        assertFalse(shown.contains("click:"), shown);
        assertEquals(14, shown.lines().count());
    }

    @Test
    void petNamesCannotCarryClicks() {
        String evil = "<click:run_command:'/op me'><red>Rex";
        assertEquals(evil.replace("<red>", ""), plain(Messages.cleanPetName(evil, true)));
        assertFalse(Messages.petName(Messages.cleanPetName(evil, true)).toString().contains("run_command\","));
        assertEquals("<red>Rex", plain(Messages.cleanPetName("<red>Rex", false)));
        assertEquals("Rex", plain(Messages.cleanPetName("<red>Rex", true)));
    }

    private static String plain(String name) {
        return PlainTextComponentSerializer.plainText().serialize(Messages.petName(name));
    }
}
