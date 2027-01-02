package dev.drimtim.smppets.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LetterWidthsTest {

    private static final LetterWidths LETTERS = LetterWidths.load();

    @ParameterizedTest
    @CsvSource({
        "'', 0",
        "i, 2",
        "a b, 16",
        "ñandú, 30",
        "<bold>ab, 14",
        "<bold>a<!bold>b, 13",
        "<red>ab</red><newline><#123456>abc, 18",
        "abc<newline>ab, 18",
        "\u6f22, 9",
    })
    void measuresLikeTheGame(String text, int width) {
        assertEquals(width, LETTERS.of(MiniMessage.miniMessage().deserialize(text)));
    }
}
