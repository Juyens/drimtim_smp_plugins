package dev.drimtim.smppets.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smppets.config.ConfigException;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExpressionTest {

    private static final Map<String, Double> VALUES = Map.of("level", 4.0, "health", 7.5, "sneaking", 1.0);

    private static double evaluate(String text) throws ConfigException {
        return Expression.parse(text, VALUES.keySet()).evaluate(VALUES::get);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            5                            ; 5
            40 + level * 3               ; 52
            (40 + level) * 3             ; 132
            10 - 2 - 3                   ; 5
            100 / 10 / 2                 ; 5
            -level + 1                   ; -3
            2 - -3                       ; 5
            7 % 4                        ; 3
            1 / 0                        ; 0
            min(level, 3) + max(1, 2)    ; 5
            round(health) + floor(1.9)   ; 9
            LEVEL                        ; 4
            health < 8 && sneaking       ; 1
            health < 8 && !sneaking      ; 0
            level == 4 || unused         ; 1
            level != 4                   ; 0
            !(level > 10)                ; 1
            level >= 4 && level <= 4     ; 1
            true && !false               ; 1
            """)
    void evaluates(String text, double expected) throws ConfigException {
        Map<String, Double> values = Map.of("level", 4.0, "health", 7.5, "sneaking", 1.0, "unused", 0.0);
        assertEquals(expected, Expression.parse(text, values.keySet()).evaluate(values::get), 1.0E-9);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "1 +", "(1", "1)", "levle * 2", "1 2", "min(1)", "nope(1)", "1..2", "level $ 2", "= 3", "{level}"
    })
    void rejectsMistakes(String text) {
        assertThrows(ConfigException.class, () -> evaluate(text));
    }

    @Test
    void saysWhatIsWrong() {
        ConfigException error = assertThrows(ConfigException.class, () -> evaluate("2 * levle"));
        assertTrue(error.getMessage().contains("levle"));
        assertTrue(error.getMessage().contains("level"));
    }

    @Test
    void randomStaysInRange() throws ConfigException {
        Expression random = Expression.parse("random(2, 4)", Set.of());
        for (int i = 0; i < 200; i++) {
            double value = random.evaluate(name -> 0);
            assertTrue(value >= 2 && value < 4);
        }
    }

    @Test
    void descriptionsShowTheLevel() throws ConfigException {
        Description description = Description.parse("Burns for {2 + level * 0.5}s, {level * 10}%", "test");
        assertEquals("Burns for 2.5s, 10%", description.at(1));
        assertEquals("Burns for 4s, 40%", description.at(4));
        assertThrows(ConfigException.class, () -> Description.parse("Burns {level", "test"));
    }
}
