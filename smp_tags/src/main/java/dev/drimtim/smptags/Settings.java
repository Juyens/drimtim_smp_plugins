package dev.drimtim.smptags;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/** An immutable snapshot of config.yml. Reloading replaces the whole snapshot. */
record Settings(
        int rows,
        boolean transparentSides,
        boolean invisibleGaps,
        boolean animatedMenu,
        double defaultPrice,
        Map<String, Double> prices) {

    /** Fixed, since the rows of options and links have three buttons. */
    static final int COLUMNS = 3;
    /** The images behind the labels are made for this width. */
    private static final int BUTTON_WIDTH = 150;

    static Settings from(ConfigurationSection config) throws ConfigException {
        Map<String, Double> prices = new HashMap<>();
        ConfigurationSection section = config.getConfigurationSection("prices");
        if (section != null) {
            for (String tag : section.getKeys(false)) {
                prices.put(tag.toLowerCase(Locale.ROOT), price(config, "prices." + tag));
            }
        }
        boolean invisibleGaps = config.getBoolean("menu.invisible-gaps");
        return new Settings(
                integer(config, "menu.rows", 4, 1, 20),
                // Gaps are only invisible with those buttons, so one setting implies the other.
                invisibleGaps || config.getBoolean("menu.transparent-button-sides"),
                invisibleGaps,
                config.getBoolean("menu.animated", true),
                config.contains("default-price") ? price(config, "default-price") : 5000,
                Map.copyOf(prices));
    }

    double priceOf(String tag) {
        return prices.getOrDefault(tag.toLowerCase(Locale.ROOT), defaultPrice);
    }

    int pageSize() {
        return COLUMNS * rows;
    }

    /** With transparent sides, what is seen of the button keeps the width of the images. */
    int buttonWidth() {
        return transparentSides ? BUTTON_WIDTH + 2 : BUTTON_WIDTH;
    }

    private static double price(ConfigurationSection config, String path) throws ConfigException {
        if (!(config.get(path) instanceof Number number)
                || !Double.isFinite(number.doubleValue())
                || number.doubleValue() < 0) {
            throw new ConfigException(path + " must be a number, 0 or higher");
        }
        return number.doubleValue();
    }

    private static int integer(ConfigurationSection config, String path, int fallback, int min, int max)
            throws ConfigException {
        Object raw = config.get(path);
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Integer number) || number < min || number > max) {
            throw new ConfigException(path + " must be a whole number from " + min + " to " + max);
        }
        return number;
    }
}
