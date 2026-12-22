package dev.drimtim.smpinvites.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Loads config.yml and messages.yml. The snapshots are read from several threads, so
 * callers should use the getters every time instead of keeping the result.
 */
public final class Configuration {

    private static final String SETTINGS_FILE = "config.yml";
    private static final String MESSAGES_FILE = "messages.yml";

    private final Plugin plugin;
    private volatile Settings settings;
    private volatile Messages messages;

    /** Starts with the defaults from the jar. Call {@link #reload()} to read the files. */
    public Configuration(Plugin plugin) {
        this.plugin = plugin;
        try {
            this.settings = readSettings(bundled(SETTINGS_FILE));
            YamlConfiguration defaults = bundled(MESSAGES_FILE);
            this.messages = Messages.from(defaults, defaults);
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("The plugin jar is damaged", e);
        }
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    /**
     * Reads both files, creating them if needed. If either is broken nothing changes.
     *
     * @return whether the files were applied
     */
    public boolean reload() {
        try {
            Settings newSettings = readSettings(load(SETTINGS_FILE));
            Messages newMessages = Messages.from(load(MESSAGES_FILE), bundled(MESSAGES_FILE));
            settings = newSettings;
            messages = newMessages;
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getSLF4JLogger().error("Could not load the configuration, keeping the previous one", e);
            return false;
        }
    }

    private Settings readSettings(YamlConfiguration yaml) {
        return Settings.from(yaml, warning -> plugin.getSLF4JLogger().warn("{}: {}", SETTINGS_FILE, warning));
    }

    private YamlConfiguration load(String name) throws IOException, InvalidConfigurationException {
        Path file = plugin.getDataPath().resolve(name);
        if (Files.notExists(file)) {
            plugin.saveResource(name, false);
        }
        try (Reader reader = Files.newBufferedReader(file)) {
            return parse(reader);
        }
    }

    private YamlConfiguration bundled(String name) throws IOException, InvalidConfigurationException {
        InputStream resource = plugin.getResource(name);
        if (resource == null) {
            throw new IOException("Missing " + name);
        }
        try (Reader reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            return parse(reader);
        }
    }

    private static YamlConfiguration parse(Reader reader) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(reader);
        return yaml;
    }
}
