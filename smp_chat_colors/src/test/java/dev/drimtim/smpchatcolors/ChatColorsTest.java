package dev.drimtim.smpchatcolors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ChatColorsTest {

    @ParameterizedTest
    @CsvSource({
        "&ahola, <green>hola",
        "&AHOLA, <green>HOLA",
        "uno &cdos &r tres, uno <red>dos </red> tres",
        "&#A8161Dhola, <#A8161D>hola",
        "&l&chola, <red>hola",
        "&c&lhola, <red><bold>hola",
        "<green>hola</green> a todos, <green>hola</green> a todos",
        "<bold>&ahola, <green>hola",
    })
    void readsCodesAndTags(String typed, String expected) {
        assertEquals(normal(MiniMessage.miniMessage().deserialize(expected)), normal(parse(typed)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hola", "Tom & Ana", "a < b > c", "<3", "", "#hola"})
    void leavesMessagesWithoutColorsAlone(String typed) {
        assertTrue(ChatColors.parse(typed).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"&a", "<red></red>", "&a "})
    void colorsAloneAreNotAMessage(String typed) {
        assertTrue(ChatColors.parse(typed).isEmpty());
    }

    @Test
    void theSymbolOfTheChannelStaysFirst() {
        assertEquals("#<green>hola", normal(parse("&a#hola")));
        assertEquals("#<green>hola", normal(parse("#&ahola")));
    }

    /** SunLight looks for these words to show the item in hand and to mention players. */
    @Test
    void wordsOfTheChatPluginStayInOnePiece() {
        assertEquals("<green>@hand", normal(parse("&a@hand")));
        assertEquals("<green>mira @hand, @Juan", normal(parse("&amira @hand, @Juan")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "&a<click:run_command:'/op me'>hola",
        "&a<hover:show_text:'x'>hola</hover>",
        "&a<insert:x>hola",
    })
    void dropsTagsThatDoMoreThanColor(String typed) {
        Component component = parse(typed);
        assertEquals("hola", PlainTextComponentSerializer.plainText().serialize(component));
        String all = normal(component);
        assertFalse(all.contains("click") || all.contains("hover") || all.contains("insert"), all);
    }

    private static Component parse(String typed) {
        return ChatColors.parse(typed).orElseThrow();
    }

    private static String normal(Component component) {
        return MiniMessage.miniMessage().serialize(component.compact());
    }
}
