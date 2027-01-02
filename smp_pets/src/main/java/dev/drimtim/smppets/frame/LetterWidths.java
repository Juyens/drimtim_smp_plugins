package dev.drimtim.smppets.frame;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;

/** Measures texts as the game does with its default font. */
public final class LetterWidths {

    private static final String FILE = "/letter-widths.txt";
    /** What the game's fallback font takes for the letters that are not in the file. */
    private static final int OTHER = 5;
    private static final int OTHER_WIDE = 9;
    /** From here on are the Asian scripts, which are twice as wide. */
    private static final int FIRST_WIDE = 0x1100;

    private final Map<Integer, Integer> widths;

    private LetterWidths(Map<Integer, Integer> widths) {
        this.widths = widths;
    }

    /** Reads the widths inside the jar: one per line, followed by the letters that have it. */
    public static LetterWidths load() {
        Map<Integer, Integer> widths = new HashMap<>();
        try (InputStream file = LetterWidths.class.getResourceAsStream(FILE)) {
            if (file == null) {
                throw new IllegalStateException("The plugin jar lacks " + FILE);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(file, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                int space = line.indexOf(' ');
                int width = Integer.parseInt(line.substring(0, space));
                line.substring(space + 1).codePoints().forEach(letter -> widths.put(letter, width));
            }
        } catch (IOException e) {
            throw new IllegalStateException("The plugin jar is damaged", e);
        }
        return new LetterWidths(widths);
    }

    /** The width of the widest line. */
    public int of(Component text) {
        Measure measure = new Measure();
        add(text, false, measure);
        return Math.max(measure.widest, measure.line);
    }

    private void add(Component text, boolean inheritedBold, Measure measure) {
        boolean bold = switch (text.decoration(TextDecoration.BOLD)) {
            case TRUE -> true;
            case FALSE -> false;
            case NOT_SET -> inheritedBold;
        };
        if (text instanceof TextComponent written) {
            written.content().codePoints().forEach(letter -> {
                if (letter == '\n') {
                    measure.widest = Math.max(measure.widest, measure.line);
                    measure.line = 0;
                } else {
                    measure.line += of(letter) + (bold ? 1 : 0);
                }
            });
        }
        text.children().forEach(child -> add(child, bold, measure));
    }

    private int of(int letter) {
        return widths.getOrDefault(letter, letter >= FIRST_WIDE ? OTHER_WIDE : OTHER);
    }

    private static final class Measure {
        private int widest;
        private int line;
    }
}
