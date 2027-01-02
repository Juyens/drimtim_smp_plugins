package dev.drimtim.smppets.menu;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * How one menu looks, from its file in the menus folder.
 *
 * @param slots where pets, skins or levels go, in order
 * @param buttons fixed items by slot
 * @param entries how each thing in {@code slots} looks, by state
 */
public record Layout(
        String title, int size, List<Integer> slots, Map<Integer, Button> buttons, Map<String, ItemTemplate> entries) {

    record Button(ItemTemplate item, @Nullable Action action) {
    }

    /** @param entries names of the entries this menu can't do without */
    public static Layout from(ConfigurationSection config, List<String> entries) throws ConfigException {
        int size = Yaml.integer(config, "size", 45, 9, 54);
        if (size % 9 != 0) {
            throw new ConfigException("size must be a multiple of 9");
        }
        List<Integer> slots = List.copyOf(config.getIntegerList("slots"));
        for (int slot : slots) {
            check(slot, size, "slots");
        }
        if (slots.isEmpty() && !entries.isEmpty()) {
            throw new ConfigException("slots is missing");
        }
        Map<String, ItemTemplate> templates = new LinkedHashMap<>();
        for (String entry : entries) {
            templates.put(entry, ItemTemplate.from(Yaml.section(config, entry)));
        }
        return new Layout(Yaml.string(config, "title"), size, slots, buttons(config, size), Map.copyOf(templates));
    }

    private static Map<Integer, Button> buttons(ConfigurationSection config, int size) throws ConfigException {
        Map<Integer, Button> buttons = new LinkedHashMap<>();
        ConfigurationSection items = Yaml.optionalSection(config, "items");
        for (String range : items.getKeys(false)) {
            ConfigurationSection section = Yaml.section(items, range);
            String path = Yaml.path(items, range);
            ItemTemplate template = ItemTemplate.from(section);
            if (template.item() == null) {
                throw new ConfigException(path + ".material is missing");
            }
            String action = Yaml.optional(section, "action");
            Button button = new Button(
                    template, action == null ? null : Yaml.constant(Action.class, action, path + ".action"));
            for (int slot : range(range, path)) {
                check(slot, size, path);
                buttons.put(slot, button);
            }
        }
        return Map.copyOf(buttons);
    }

    /** Reads {@code 40} or {@code 9-26}. Later entries go over earlier ones. */
    static List<Integer> range(String text, String path) throws ConfigException {
        if (!text.matches("\\d{1,2}(-\\d{1,2})?")) {
            throw new ConfigException(path + " must be a slot such as 40, or several such as 9-26");
        }
        String[] ends = text.split("-");
        List<Integer> slots = new ArrayList<>();
        for (int slot = Integer.parseInt(ends[0]); slot <= Integer.parseInt(ends[ends.length - 1]); slot++) {
            slots.add(slot);
        }
        return slots;
    }

    private static void check(int slot, int size, String path) throws ConfigException {
        if (slot < 0 || slot >= size) {
            throw new ConfigException(path + ": this menu has no slot " + slot);
        }
    }

    ItemTemplate entry(String name) {
        ItemTemplate template = entries.get(name);
        if (template == null) {
            throw new IllegalArgumentException("No entry " + name);
        }
        return template;
    }
}
