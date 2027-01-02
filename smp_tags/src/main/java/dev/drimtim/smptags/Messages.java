package dev.drimtim.smptags;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;

/** An immutable snapshot of messages.yml, where each message is one or more lines. */
final class Messages {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Map<MessageKey, List<String>> templates;
    private final TagResolver prefix;

    private Messages(Map<MessageKey, List<String>> templates, TagResolver prefix) {
        this.templates = templates;
        this.prefix = prefix;
    }

    /**
     * @param config the server's messages.yml
     * @param defaults the messages.yml inside the jar, for whatever the other one lacks
     */
    static Messages from(ConfigurationSection config, ConfigurationSection defaults) {
        Map<MessageKey, List<String>> templates = new EnumMap<>(MessageKey.class);
        for (MessageKey key : MessageKey.values()) {
            templates.put(key, read(config, defaults, key.path()));
        }
        Component prefix = MINI_MESSAGE.deserialize(String.join("", read(config, defaults, "prefix")));
        return new Messages(templates, Placeholder.component("prefix", prefix));
    }

    private static List<String> read(ConfigurationSection config, ConfigurationSection defaults, String path) {
        ConfigurationSection source = config.contains(path) ? config : defaults;
        if (source.isList(path)) {
            return List.copyOf(source.getStringList(path));
        }
        String value = source.getString(path);
        if (value == null) {
            throw new IllegalStateException("The bundled messages.yml lacks " + path);
        }
        return List.of(value);
    }

    /** A value that is shown as it is, without reading any formatting in it. */
    static TagResolver text(String tag, Object value) {
        return Placeholder.unparsed(tag, String.valueOf(value));
    }

    static TagResolver component(String tag, Component value) {
        return Placeholder.component(tag, value);
    }

    /** Lines are read one by one, so a style left open ends with its line. */
    Component get(MessageKey key, TagResolver... placeholders) {
        TagResolver resolver = TagResolver.resolver(TagResolver.resolver(placeholders), prefix);
        return Component.join(
                JoinConfiguration.newlines(),
                templates.getOrDefault(key, List.of()).stream()
                        .map(line -> MINI_MESSAGE.deserialize(line, resolver))
                        .toList());
    }

    /** A color written as a name or as #RRGGBB, or white if it is neither. */
    TextColor color(MessageKey key) {
        String value = String.join("", templates.getOrDefault(key, List.of())).toLowerCase(Locale.ROOT);
        TextColor color = value.startsWith("#") ? TextColor.fromHexString(value) : NamedTextColor.NAMES.value(value);
        return color == null ? NamedTextColor.WHITE : color;
    }

    /** Sends a message, unless it was left empty in messages.yml. */
    void send(Audience audience, MessageKey key, TagResolver... placeholders) {
        if (templates.getOrDefault(key, List.of()).stream().anyMatch(line -> !line.isEmpty())) {
            audience.sendMessage(get(key, placeholders));
        }
    }
}
