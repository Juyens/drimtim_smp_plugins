package dev.drimtim.smppets.config;

import dev.drimtim.smppets.ability.Effects;
import dev.drimtim.smppets.fragment.FragmentType;
import dev.drimtim.smppets.frame.Frame;
import dev.drimtim.smppets.frame.FramePack;
import dev.drimtim.smppets.menu.Layout;
import dev.drimtim.smppets.menu.Layouts;
import dev.drimtim.smppets.model.BundledModels;
import dev.drimtim.smppets.pet.PetType;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Loads every file of the plugin. Callers should use the getters every time instead of
 * keeping the result, since a reload replaces it.
 */
public final class Configuration {

    private static final String SETTINGS_FILE = "config.yml";
    private static final String MESSAGES_FILE = "messages.yml";
    private static final String FRAGMENTS_FILE = "fragments.yml";
    private static final String MENUS_FOLDER = "menus";
    private static final String PETS_FOLDER = "pets";
    private static final String EXTENSION = ".yml";
    private static final String FRAMES_FOLDER = "frames";
    private static final String DEFAULT_FRAME = "default";
    private static final String PACK_FILE = "pack.zip";

    /** Explains every option. It is not a .yml, so it is never loaded as a pet. */
    private static final String EXAMPLE_FILE = PETS_FOLDER + "/EXAMPLE.txt";

    /** Copied the first time only, so deleting one of these pets is enough to get rid of it. */
    private static final List<String> BUNDLED_PETS = Stream.concat(
            BundledModels.PETS.stream(),
            Stream.of("duck", "cat", "fire_elemental", "ice_elemental", "air_elemental", "nature_elemental",
                    "rock_elemental")).toList();

    private final Plugin plugin;
    private final Effects effects;
    private Settings settings;
    private Messages messages;
    private Layouts layouts;
    private Catalog catalog = Catalog.EMPTY;
    private Map<String, Frame> frames = Map.of();

    /** Starts with the defaults from the jar. Call {@link #reload()} to read the files. */
    public Configuration(Plugin plugin, Effects effects) {
        this.plugin = plugin;
        this.effects = effects;
        try {
            this.settings = Settings.from(bundled(SETTINGS_FILE));
            YamlConfiguration defaults = bundled(MESSAGES_FILE);
            this.messages = Messages.from(defaults, defaults);
            this.layouts = readLayouts(this::bundled);
        } catch (IOException | InvalidConfigurationException | ConfigException e) {
            throw new IllegalStateException("The plugin jar is damaged", e);
        }
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public Layouts layouts() {
        return layouts;
    }

    public Catalog catalog() {
        return catalog;
    }

    /** The frame around the name of a pet, or null if it has none. */
    public @Nullable Frame frameOf(PetType pet) {
        Frame own = frames.get(pet.frame() == null ? pet.id() : pet.frame());
        return own == null ? frames.get(DEFAULT_FRAME) : own;
    }

    /**
     * Reads every file, creating them if needed. A broken pet is left out and the rest
     * still load. If any other file is broken nothing changes.
     *
     * @return whether everything was fine
     */
    public boolean reload() {
        Settings newSettings;
        Messages newMessages;
        Map<String, FragmentType> fragments;
        Layouts newLayouts;
        String file = SETTINGS_FILE;
        try {
            newSettings = Settings.from(load(SETTINGS_FILE));
            file = MESSAGES_FILE;
            newMessages = Messages.from(load(MESSAGES_FILE), bundled(MESSAGES_FILE));
            file = FRAGMENTS_FILE;
            fragments = FragmentType.readAll(load(FRAGMENTS_FILE));
            file = MENUS_FOLDER;
            newLayouts = readLayouts(this::load);
        } catch (IOException | InvalidConfigurationException | ConfigException e) {
            plugin.getSLF4JLogger().error("{}: {}. Nothing was changed", file, e.getMessage());
            return false;
        }
        Map<String, PetType> pets = new LinkedHashMap<>();
        boolean complete = loadPets(fragments.keySet(), pets);
        frames = newSettings.frames() ? loadFrames() : Map.of();
        settings = newSettings;
        messages = newMessages;
        layouts = newLayouts;
        catalog = new Catalog(fragments, pets);
        plugin.getSLF4JLogger().info("Loaded {} pets and {} fragments", pets.size(), fragments.size());
        return complete;
    }

    private Map<String, Frame> loadFrames() {
        Path folder = plugin.getDataPath().resolve(FRAMES_FOLDER);
        try {
            if (Files.notExists(folder)) {
                plugin.saveResource(FRAMES_FOLDER + "/" + DEFAULT_FRAME + ".png", false);
            }
            return FramePack.build(folder, plugin.getDataPath().resolve(PACK_FILE), plugin.getSLF4JLogger());
        } catch (IOException e) {
            plugin.getSLF4JLogger().error("Could not make the frames, so names go without them", e);
            return Map.of();
        }
    }

    private boolean loadPets(Set<String> fragments, Map<String, PetType> pets) {
        Path folder = plugin.getDataPath().resolve(PETS_FOLDER);
        if (Files.notExists(folder)) {
            BUNDLED_PETS.forEach(pet -> plugin.saveResource(PETS_FOLDER + "/" + pet + EXTENSION, false));
        }
        if (Files.notExists(plugin.getDataPath().resolve(EXAMPLE_FILE))) {
            plugin.saveResource(EXAMPLE_FILE, false);
        }
        List<Path> files;
        try (Stream<Path> found = Files.list(folder)) {
            files = found.filter(path -> path.toString().endsWith(EXTENSION)).sorted().toList();
        } catch (IOException e) {
            plugin.getSLF4JLogger().error("Could not read the pets folder", e);
            return false;
        }
        boolean complete = true;
        for (Path file : files) {
            String name = file.getFileName().toString();
            String id = name.substring(0, name.length() - EXTENSION.length());
            try {
                pets.put(id, PetType.read(id, read(file), fragments, effects));
            } catch (IOException | InvalidConfigurationException | ConfigException e) {
                plugin.getSLF4JLogger().error("{}/{}: {}. This pet was left out", PETS_FOLDER, name, e.getMessage());
                complete = false;
            }
        }
        return complete;
    }

    @FunctionalInterface
    private interface Source {
        YamlConfiguration read(String name) throws IOException, InvalidConfigurationException;
    }

    private static Layouts readLayouts(Source source)
            throws IOException, InvalidConfigurationException, ConfigException {
        return new Layouts(
                readLayout(source, "main", "pet"),
                readLayout(source, "pet"),
                readLayout(source, "unlock", "pet"),
                readLayout(source, "skins", "skin"),
                readLayout(source, "levels", "unlocked", "locked"));
    }

    private static Layout readLayout(Source source, String name, String... entries)
            throws IOException, InvalidConfigurationException, ConfigException {
        try {
            return Layout.from(source.read(MENUS_FOLDER + "/" + name + EXTENSION), List.of(entries));
        } catch (ConfigException e) {
            throw new ConfigException(name + EXTENSION + ": " + e.getMessage());
        }
    }

    private YamlConfiguration load(String name) throws IOException, InvalidConfigurationException {
        Path file = plugin.getDataPath().resolve(name);
        if (Files.notExists(file)) {
            plugin.saveResource(name, false);
        }
        return read(file);
    }

    private static YamlConfiguration read(Path file) throws IOException, InvalidConfigurationException {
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
