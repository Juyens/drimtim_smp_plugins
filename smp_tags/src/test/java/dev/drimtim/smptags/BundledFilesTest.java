package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class BundledFilesTest {

    @Test
    void settingsLoad() throws Exception {
        Settings settings = Settings.from(bundled("config.yml"));

        assertEquals(15, settings.pageSize());
        assertEquals(15000, settings.priceOf("starsky"));
        assertEquals(15000, settings.priceOf("Starsky"));
        assertEquals(settings.defaultPrice(), settings.priceOf("a_new_tag"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"default-price: -1", "default-price: free", "prices: {egg: .inf}", "menu: {rows: 0}"})
    void mistakesAreRejected(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);

        assertThrows(ConfigException.class, () -> Settings.from(yaml));
    }

    @ParameterizedTest
    @EnumSource(MessageKey.class)
    void everyMessageExists(MessageKey key) throws Exception {
        YamlConfiguration yaml = bundled("messages.yml");

        assertFalse(plain(Messages.from(yaml, yaml).get(key)).isBlank());
    }

    @Test
    void missingMessagesUseTheDefaultAndValuesAreNotParsed() throws Exception {
        Messages messages = Messages.from(new YamlConfiguration(), bundled("messages.yml"));

        assertEquals(
                "Tag: <red>Egg\n» Price: $1,000\n\n→ Click to buy",
                plain(messages.get(
                        MessageKey.TOOLTIP_BUY, Messages.text("name", "<red>Egg"), Messages.text("price", "1,000"))));
    }

    @Test
    void colorsCanBeNamesOrHex() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("border: {balance: '#E6AA32', button: gray, bubbles-on: nonsense}");
        Messages messages = Messages.from(yaml, bundled("messages.yml"));

        assertEquals(TextColor.color(0xE6AA32), messages.color(MessageKey.BORDER_BALANCE));
        assertEquals(NamedTextColor.GRAY, messages.color(MessageKey.BORDER_BUTTON));
        assertEquals(NamedTextColor.WHITE, messages.color(MessageKey.BORDER_BUBBLES_ON));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static YamlConfiguration bundled(String name) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(BundledFilesTest.class.getResourceAsStream("/" + name)), StandardCharsets.UTF_8)) {
            yaml.load(reader);
        }
        return yaml;
    }
}
