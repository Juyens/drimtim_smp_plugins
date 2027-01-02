package dev.drimtim.smppets.fragment;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import dev.drimtim.smppets.item.ItemSpec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/** A kind of fragment from fragments.yml. Name and lore are MiniMessage. */
public record FragmentType(String id, String name, List<String> lore, ItemSpec item) {

    public static Map<String, FragmentType> readAll(ConfigurationSection root) throws ConfigException {
        Map<String, FragmentType> fragments = new LinkedHashMap<>();
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = Yaml.section(root, id);
            fragments.put(Yaml.identifier(id, id), new FragmentType(
                    id,
                    Yaml.string(section, "name"),
                    List.copyOf(section.getStringList("lore")),
                    ItemSpec.from(Yaml.section(section, "item"))));
        }
        return fragments;
    }
}
