package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class WaitingScreenTest {

    @Test
    void barGrowsButNeverFillsUp() {
        assertEquals(0, WaitingScreen.done(Duration.ofSeconds(-5), Duration.ofSeconds(80)));
        assertEquals(12, WaitingScreen.done(Duration.ofSeconds(40), Duration.ofSeconds(40)));
        assertEquals(23, WaitingScreen.done(Duration.ofSeconds(500), Duration.ZERO));
    }

    @Test
    void saysWhatIsLeft() throws Exception {
        String halfway = body(Duration.ofSeconds(38));
        assertTrue(halfway.contains("About 40 seconds left"), halfway);
        assertEquals(24, halfway.chars().filter(letter -> letter == '█').count());
        assertTrue(body(Duration.ZERO).contains("Just a few more seconds"));
    }

    private static String body(Duration left) throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(WaitingScreenTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8)) {
            config.load(reader);
        }
        return PlainTextComponentSerializer.plainText().serialize(WaitingScreen.read(config).body(Duration.ofSeconds(40), left));
    }
}
