package dev.drimtim.smppets.menu;

import dev.drimtim.smppets.config.ConfigException;
import dev.drimtim.smppets.config.Yaml;
import dev.drimtim.smppets.item.ItemSpec;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * An item of a menu, with words left to fill in.
 *
 * @param item null when it takes the icon of whatever it shows
 */
record ItemTemplate(@Nullable ItemSpec item, String name, List<String> lore) {

    static ItemTemplate from(ConfigurationSection section) throws ConfigException {
        return new ItemTemplate(
                section.contains("material") ? ItemSpec.from(section) : null,
                section.getString("name", ""),
                List.copyOf(section.getStringList("lore")));
    }
}
