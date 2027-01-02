package dev.drimtim.smptags;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Loads config.yml and messages.yml. Callers should use the getters every time instead of
 * keeping the result, since a reload replaces it.
 */
final class Configuration {

    private static final String SETTINGS_FILE = "config.yml";
    private static final String MESSAGES_FILE = "messages.yml";
    private static final String ANIMATIONS_FOLDER = "animations";
    private static final String PACK_FILE = "pack.zip";

    private final Plugin plugin;
    private Settings settings;
    private Messages messages;
    /** Read from other threads, every time a tag moves. */
    private volatile Map<String, Animation> animations = Map.of();

    /** Starts with the defaults from the jar. Call {@link #reload()} to read the files. */
    Configuration(Plugin plugin) {
        this.plugin = plugin;
        try {
            this.settings = Settings.from(bundled(SETTINGS_FILE));
            YamlConfiguration defaults = bundled(MESSAGES_FILE);
            this.messages = Messages.from(defaults, defaults);
        } catch (IOException | InvalidConfigurationException | ConfigException e) {
            throw new IllegalStateException("The plugin jar is damaged", e);
        }
    }

    Settings settings() {
        return settings;
    }

    Messages messages() {
        return messages;
    }

    /** The tags that move, by their id. */
    Map<String, Animation> animations() {
        return animations;
    }

    /**
     * Reads both files, creating them if needed, and the animations. If either file is broken
     * nothing changes.
     *
     * @return whether everything was fine
     */
    boolean reload() {
        String file = SETTINGS_FILE;
        try {
            Settings newSettings = Settings.from(load(SETTINGS_FILE));
            file = MESSAGES_FILE;
            messages = Messages.from(load(MESSAGES_FILE), bundled(MESSAGES_FILE));
            settings = newSettings;
            loadAnimations();
            return true;
        } catch (IOException | InvalidConfigurationException | ConfigException e) {
            plugin.getSLF4JLogger().error("{}: {}. Nothing was changed", file, e.getMessage());
            return false;
        }
    }

    private void loadAnimations() {
        Path folder = plugin.getDataPath();
        try {
            animations = AnimationPack.build(
                    folder.resolve(ANIMATIONS_FOLDER), folder.resolve(PACK_FILE), plugin.getSLF4JLogger());
        } catch (IOException e) {
            plugin.getSLF4JLogger().error("Could not read the animations, so the tags stay as they were", e);
        }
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
