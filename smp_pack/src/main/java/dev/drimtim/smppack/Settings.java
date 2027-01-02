package dev.drimtim.smppack;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.ConfigurationSection;

/** What {@code config.yml} says. */
record Settings(
        PackFile pack, Duration maxBuild, Duration maxWait, WaitingScreen waiting, Component prompt, Component declined, Component failed, Component notReady) {

    /** @param plugins the folder that {@code pack.file} starts from */
    static Settings read(ConfigurationSection config, Path plugins) {
        return new Settings(
                new PackFile(
                        plugins.resolve(config.getString("pack.file", "")), config.getString("pack.url", ""), sources(config, plugins)),
                Duration.ofSeconds(config.getLong("pack.max-build-seconds")),
                Duration.ofSeconds(config.getLong("max-seconds")),
                WaitingScreen.read(config),
                text(config, "messages.prompt"),
                text(config, "messages.declined"),
                text(config, "messages.failed"),
                text(config, "messages.not-ready"));
    }

    private static List<PackSource> sources(ConfigurationSection config, Path plugins) {
        return config.getMapList("pack.sources").stream()
                .map(source -> new PackSource(
                        plugins.resolve(String.valueOf(source.get("file"))), String.valueOf(source.get("folder"))))
                .toList();
    }

    private static Component text(ConfigurationSection config, String path) {
        return MiniMessage.miniMessage().deserialize(String.join("<newline>", config.getStringList(path)));
    }
}
