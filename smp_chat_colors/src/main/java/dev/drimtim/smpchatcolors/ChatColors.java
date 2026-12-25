package dev.drimtim.smpchatcolors;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** Reads the colors of a message: codes such as {@code &a} and {@code &#A8161D}, and MiniMessage. */
final class ChatColors {

    /** Only what changes how the text looks: no clicks, hovers or anything that runs commands. */
    private static final MiniMessage MINI_MESSAGE = MiniMessage.builder()
            .tags(TagResolver.resolver(
                    StandardTags.color(),
                    StandardTags.decorations(),
                    StandardTags.gradient(),
                    StandardTags.rainbow(),
                    StandardTags.reset()))
            .build();

    private static final Map<Character, String> TAGS = Map.ofEntries(
            Map.entry('0', "black"),
            Map.entry('1', "dark_blue"),
            Map.entry('2', "dark_green"),
            Map.entry('3', "dark_aqua"),
            Map.entry('4', "dark_red"),
            Map.entry('5', "dark_purple"),
            Map.entry('6', "gold"),
            Map.entry('7', "gray"),
            Map.entry('8', "dark_gray"),
            Map.entry('9', "blue"),
            Map.entry('a', "green"),
            Map.entry('b', "aqua"),
            Map.entry('c', "red"),
            Map.entry('d', "light_purple"),
            Map.entry('e', "yellow"),
            Map.entry('f', "white"),
            Map.entry('k', "obfuscated"),
            Map.entry('l', "bold"),
            Map.entry('m', "strikethrough"),
            Map.entry('n', "underlined"),
            Map.entry('o', "italic"),
            Map.entry('r', "reset"));

    private static final Pattern HEX_CODE = Pattern.compile("&(#[0-9a-fA-F]{6})");
    private static final Pattern CODE = Pattern.compile("&([0-9a-fk-orA-FK-OR])");

    /** Colors at the start, followed by a symbol that may choose the chat channel. */
    private static final Pattern COLORED_SYMBOL = Pattern.compile("^((?:<[^<>]+>)+)([#!$.:])");

    private static final TextReplacementConfig WITHOUT_OTHER_TAGS = TextReplacementConfig.builder()
            .match("</?[!?#]?[a-zA-Z_][^<>]*>")
            .replacement("")
            .build();

    private ChatColors() {}

    /** The message with its colors, or empty if it has none. */
    static Optional<Component> parse(String message) {
        String tags = HEX_CODE.matcher(message).replaceAll("<reset><$1>");
        tags = CODE.matcher(tags).replaceAll(match -> tagOf(match.group(1).charAt(0)));
        // Chat plugins look at the first character, so the symbol goes before the colors.
        tags = COLORED_SYMBOL.matcher(tags).replaceFirst("$2$1");

        Component colored = MINI_MESSAGE.deserialize(tags);
        if (PlainTextComponentSerializer.plainText().serialize(colored).equals(message)) {
            return Optional.empty();
        }
        // The chat plugin may read tags again, and it could accept the ones refused here.
        Component clean = colored.replaceText(WITHOUT_OTHER_TAGS);
        return PlainTextComponentSerializer.plainText().serialize(clean).isBlank()
                ? Optional.empty()
                : Optional.of(clean);
    }

    /** As in the game, a color also ends the styles before it. */
    private static String tagOf(char code) {
        char lower = Character.toLowerCase(code);
        String tag = "<" + TAGS.get(lower) + ">";
        return Character.digit(lower, 16) >= 0 ? "<reset>" + tag : tag;
    }
}
