package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Text with formulas of the level in braces, such as {@code Burns for {2 + level * 0.1}s}. */
public final class Description {

    private static final Set<String> VARIABLES = Set.of("level");

    /** There is always one more text than formulas, since they alternate. */
    private final List<String> texts;
    private final List<Expression> formulas;

    private Description(List<String> texts, List<Expression> formulas) {
        this.texts = texts;
        this.formulas = formulas;
    }

    static Description parse(String text, String path) throws ConfigException {
        List<String> texts = new ArrayList<>();
        List<Expression> formulas = new ArrayList<>();
        int position = 0;
        int open;
        while ((open = text.indexOf('{', position)) >= 0) {
            int close = text.indexOf('}', open);
            if (close < 0) {
                throw new ConfigException(path + ": a { is never closed");
            }
            texts.add(text.substring(position, open));
            try {
                formulas.add(Expression.parse(text.substring(open + 1, close), VARIABLES));
            } catch (ConfigException e) {
                throw new ConfigException(path + ": " + e.getMessage());
            }
            position = close + 1;
        }
        texts.add(text.substring(position));
        return new Description(List.copyOf(texts), List.copyOf(formulas));
    }

    public String at(int level) {
        StringBuilder result = new StringBuilder(texts.getFirst());
        for (int i = 0; i < formulas.size(); i++) {
            result.append(format(formulas.get(i).evaluate(name -> level))).append(texts.get(i + 1));
        }
        return result.toString();
    }

    private static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
