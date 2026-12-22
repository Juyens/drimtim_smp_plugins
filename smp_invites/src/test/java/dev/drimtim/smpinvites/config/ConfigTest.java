package dev.drimtim.smpinvites.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smpinvites.TestConfig;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ConfigTest {

    @Test
    void theBundledSettingsAreValid() {
        assertEquals(3, TestConfig.settings().invites().defaultAmount());
    }

    @Test
    void anEmptyFileGivesTheBundledValues() {
        Settings empty = Settings.from(new YamlConfiguration(), warning -> { });
        Settings bundled = TestConfig.settings();
        assertEquals(bundled.access(), empty.access());
        assertEquals(bundled.tree(), empty.tree());
        assertEquals(bundled.invites().cooldown(), empty.invites().cooldown());
        assertEquals(bundled.invites().namePattern().pattern(), empty.invites().namePattern().pattern());
    }

    @Test
    void invalidSettingsFallBackToSafeValuesWithAWarning() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("access.enforce", "nope");
        yaml.set("invites.default-amount", -4);
        yaml.set("invites.name-pattern", "[");
        yaml.set("tree.depth", 99);
        yaml.set("date-format", "bogus");
        List<String> warnings = new ArrayList<>();
        Settings settings = Settings.from(yaml, warnings::add);

        assertEquals(5, warnings.size(), warnings::toString);
        assertTrue(settings.access().enforce());
        assertEquals(0, settings.invites().defaultAmount());
        assertEquals(5, settings.tree().depth());
        assertTrue(settings.invites().namePattern().matcher("Juan").matches());
    }

    @ParameterizedTest
    @EnumSource(MessageKey.class)
    void everyMessageIsBundled(MessageKey key) {
        assertNotNull(TestConfig.bundled("messages.yml").getString(key.path()));
    }

    @Test
    void missingMessagesUseTheBundledOnes() {
        YamlConfiguration custom = new YamlConfiguration();
        custom.set("prefix", "[X] ");
        Messages messages = Messages.from(custom, TestConfig.bundled("messages.yml"));
        assertEquals("[X] You have no invites left.", plain(messages.get(MessageKey.INVITE_NONE_LEFT)));
    }

    @Test
    void valuesCantInjectFormatting() {
        YamlConfiguration bundled = TestConfig.bundled("messages.yml");
        Component component = Messages.from(bundled, bundled)
                .get(MessageKey.TREE_JOINED, Messages.text("player", "<click:run_command:'/op x'>hi"));
        assertEquals("<click:run_command:'/op x'>hi", plain(component));
        assertNull(component.clickEvent());
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
