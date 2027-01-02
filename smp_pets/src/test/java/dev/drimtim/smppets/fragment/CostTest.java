package dev.drimtim.smppets.fragment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smppets.config.ConfigException;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

class CostTest {

    @Test
    void formulasGrowWithTheLevel() throws ConfigException {
        MemoryConfiguration section = new MemoryConfiguration();
        section.set("fire", "3 + level");
        assertEquals(Map.of("fire", 5), Cost.forLevel(section, Set.of("fire"), 2).amounts());
        assertEquals(Map.of("fire", 22), Cost.forLevel(section, Set.of("fire"), 19).amounts());
        assertThrows(ConfigException.class, () -> Cost.forLevel(section, Set.of("ice"), 2));
    }

    @Test
    void everyTypeHasToBeCovered() {
        Cost cost = new Cost(Map.of("fire", 3, "ice", 1));
        assertTrue(cost.isCoveredBy(Map.of("fire", 3, "ice", 5)));
        assertFalse(cost.isCoveredBy(Map.of("fire", 99)));
        assertTrue(Cost.FREE.isCoveredBy(Map.of()));
    }
}
