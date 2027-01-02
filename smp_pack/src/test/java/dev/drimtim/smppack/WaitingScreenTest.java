package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WaitingScreenTest {

    private static final Duration EXPECTED = Duration.ofSeconds(80);

    @TempDir
    private Path folder;

    @Test
    void barGrowsButNeverFillsUp() {
        assertEquals(0, WaitingScreen.done(Duration.ofSeconds(-5), EXPECTED));
        assertEquals(12, WaitingScreen.done(Duration.ofSeconds(40), EXPECTED));
        assertEquals(23, WaitingScreen.done(Duration.ofSeconds(500), EXPECTED));
    }

    @Test
    void saysWhatIsLeft() throws Exception {
        String halfway = body(Duration.ofSeconds(40));
        assertTrue(halfway.contains("About 40 seconds left"), halfway);
        assertEquals(24, halfway.chars().filter(letter -> letter == '█').count());
        assertTrue(body(Duration.ofSeconds(90)).contains("Just a few more seconds"));
    }

    @Test
    void nextGuessIsWhatTheLastBuildTook() throws IOException {
        BuildTimes times = new BuildTimes(folder.resolve("new/seconds.txt"));
        assertEquals(Duration.ofSeconds(90), times.expected());
        times.record(Instant.ofEpochSecond(100), Instant.ofEpochSecond(147));
        assertEquals(Duration.ofSeconds(47), times.expected());
        times.record(Instant.ofEpochSecond(100), Instant.ofEpochSecond(90));
        times.record(Instant.ofEpochSecond(100), Instant.ofEpochSecond(100_000));
        assertEquals(Duration.ofSeconds(47), times.expected());
        Files.writeString(folder.resolve("new/seconds.txt"), "nonsense");
        assertEquals(Duration.ofSeconds(90), times.expected());
    }

    private static String body(Duration elapsed) throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(WaitingScreenTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8)) {
            config.load(reader);
        }
        return PlainTextComponentSerializer.plainText().serialize(WaitingScreen.read(config).body(elapsed, EXPECTED));
    }
}
