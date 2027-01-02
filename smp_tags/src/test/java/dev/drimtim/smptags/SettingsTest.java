package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SettingsTest {

    @Test
    void buttonsFollowThePackAndNotTheGaps() throws ConfigException {
        assertEquals(150, settings(false, false).buttonWidth());
        assertEquals(152, settings(true, false).buttonWidth());
        assertFalse(settings(true, false).invisibleGaps());
        assertEquals(152, settings(true, true).buttonWidth());
    }

    @Test
    void invisibleGapsAloneStillWork() throws ConfigException {
        assertEquals(152, settings(false, true).buttonWidth());
    }

    private static Settings settings(boolean transparentSides, boolean invisibleGaps) throws ConfigException {
        YamlConfiguration config = new YamlConfiguration();
        config.set("menu.transparent-button-sides", transparentSides);
        config.set("menu.invisible-gaps", invisibleGaps);
        return Settings.from(config);
    }
}
