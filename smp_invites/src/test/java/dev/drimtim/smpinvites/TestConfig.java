package dev.drimtim.smpinvites;

import dev.drimtim.smpinvites.config.Settings;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.bukkit.configuration.file.YamlConfiguration;

/** Loads the bundled files, so tests run against the configuration the plugin ships. */
public final class TestConfig {

    private TestConfig() {
    }

    public static YamlConfiguration bundled(String name) {
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(TestConfig.class.getResourceAsStream("/" + name)), StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(reader);
            return yaml;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The default settings with some values replaced, as path, value, path, value... */
    public static Settings settings(Object... overrides) {
        YamlConfiguration yaml = bundled("config.yml");
        for (int i = 0; i < overrides.length; i += 2) {
            yaml.set((String) overrides[i], overrides[i + 1]);
        }
        List<String> warnings = new ArrayList<>();
        Settings settings = Settings.from(yaml, warnings::add);
        if (!warnings.isEmpty()) {
            throw new IllegalArgumentException(warnings.toString());
        }
        return settings;
    }
}
