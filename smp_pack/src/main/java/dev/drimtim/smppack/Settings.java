package dev.drimtim.smppack;

import java.nio.file.Path;
import java.time.Duration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.ConfigurationSection;

/** What {@code config.yml} says. */
record Settings(
        PackFile pack, Duration maxWait, Component prompt, Component declined, Component failed, Component notReady) {

    /** @param plugins the folder that {@code pack.file} starts from */
    static Settings read(ConfigurationSection config, Path plugins) {
        return new Settings(
                new PackFile(plugins.resolve(config.getString("pack.file", "")), config.getString("pack.url", "")),
                Duration.ofSeconds(config.getLong("max-seconds")),
                text(config, "messages.prompt"),
                text(config, "messages.declined"),
                text(config, "messages.failed"),
                text(config, "messages.not-ready"));
    }

    private static Component text(ConfigurationSection config, String path) {
        return MiniMessage.miniMessage().deserialize(String.join("<newline>", config.getStringList(path)));
    }
}
