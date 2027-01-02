package dev.drimtim.smppets.config;

import java.util.EnumMap;
import java.util.Map;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import org.bukkit.configuration.ConfigurationSection;

/**
 * An immutable snapshot of messages.yml.
 *
 * <p>Values are inserted with {@link #text}, which never parses them, so a player name
 * or command argument can't inject formatting or click actions.
 */
public final class Messages {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    /** All that players with permission can use in names: no clicks, hovers or line breaks. */
    private static final MiniMessage COLORS = MiniMessage.builder()
            .tags(TagResolver.resolver(
                    StandardTags.color(), StandardTags.gradient(), StandardTags.rainbow(), StandardTags.reset()))
            .build();

    private final Map<MessageKey, String> templates;
    private final TagResolver prefix;

    private Messages(Map<MessageKey, String> templates, TagResolver prefix) {
        this.templates = templates;
        this.prefix = prefix;
    }

    /**
     * @param config the server's messages.yml
     * @param defaults the messages.yml inside the jar, for whatever the other one lacks
     */
    public static Messages from(ConfigurationSection config, ConfigurationSection defaults) {
        Map<MessageKey, String> templates = new EnumMap<>(MessageKey.class);
        for (MessageKey key : MessageKey.values()) {
            templates.put(key, read(config, defaults, key.path()));
        }
        Component prefix = MINI_MESSAGE.deserialize(read(config, defaults, "prefix"));
        return new Messages(templates, Placeholder.component("prefix", prefix));
    }

    private static String read(ConfigurationSection config, ConfigurationSection defaults, String path) {
        String value = config.getString(path);
        if (value == null) {
            value = defaults.getString(path);
        }
        if (value == null) {
            throw new IllegalStateException("The bundled messages.yml lacks " + path);
        }
        return value;
    }

    /** Formats text written by the server's staff in a configuration file. */
    public static Component format(String text, TagResolver... values) {
        return MINI_MESSAGE.deserialize(text, values);
    }

    /** Formats the name a player gave a pet, where only colors mean anything. */
    public static Component petName(String name) {
        return COLORS.deserialize(name);
    }

    /** Turns what a player typed into a name that can be stored, with colors only if allowed. */
    public static String cleanPetName(String input, boolean colors) {
        return colors ? input : COLORS.escapeTags(input);
    }

    public static TagResolver text(String tag, Object value) {
        return Placeholder.unparsed(tag, String.valueOf(value));
    }

    public static TagResolver component(String tag, Component value) {
        return Placeholder.component(tag, value);
    }

    public Component get(MessageKey key, TagResolver... placeholders) {
        return MINI_MESSAGE.deserialize(
                templates.getOrDefault(key, ""), TagResolver.resolver(placeholders), prefix);
    }

    /** Sends a message, unless it was left empty in messages.yml. */
    public void send(Audience audience, MessageKey key, TagResolver... placeholders) {
        if (!templates.getOrDefault(key, "").isEmpty()) {
            audience.sendMessage(get(key, placeholders));
        }
    }
}
