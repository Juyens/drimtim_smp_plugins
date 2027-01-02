package dev.drimtim.smppets.ability;

import dev.drimtim.smppets.config.ConfigException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import java.util.function.ToDoubleFunction;

/**
 * A formula such as {@code 40 + level * 3} or {@code health < 10 && sneaking}.
 *
 * <p>It is parsed once, when the configuration loads, so a typo shows up there and not in
 * the middle of a fight. True is 1 and false is 0. Dividing by zero gives 0.
 */
@FunctionalInterface
public interface Expression {

    double evaluate(ToDoubleFunction<String> variables);

    default boolean test(ToDoubleFunction<String> variables) {
        return evaluate(variables) != 0;
    }

    static Expression constant(double value) {
        return variables -> value;
    }

    /** @param variables the names the formula may use */
    static Expression parse(String text, Set<String> variables) throws ConfigException {
        return new Parser(text, variables).parse();
    }

    /** A recursive descent parser, one method per level of precedence. */
    final class Parser {

        private static final int MAX_LENGTH = 500;

        private final String text;
        private final Set<String> variables;
        private int position;

        private Parser(String text, Set<String> variables) {
            this.text = text;
            this.variables = variables;
        }

        private Expression parse() throws ConfigException {
            if (text.length() > MAX_LENGTH) {
                throw new ConfigException("the formula is too long");
            }
            Expression result = or();
            skipSpaces();
            if (position < text.length()) {
                throw error("unexpected \"" + text.charAt(position) + "\"");
            }
            return result;
        }

        private Expression or() throws ConfigException {
            Expression left = and();
            while (take("||")) {
                Expression first = left;
                Expression second = and();
                left = values -> first.test(values) || second.test(values) ? 1 : 0;
            }
            return left;
        }

        private Expression and() throws ConfigException {
            Expression left = comparison();
            while (take("&&")) {
                Expression first = left;
                Expression second = comparison();
                left = values -> first.test(values) && second.test(values) ? 1 : 0;
            }
            return left;
        }

        private Expression comparison() throws ConfigException {
            Expression left = sum();
            if (take("<=")) {
                return combine(left, sum(), (a, b) -> a <= b ? 1 : 0);
            }
            if (take(">=")) {
                return combine(left, sum(), (a, b) -> a >= b ? 1 : 0);
            }
            if (take("==")) {
                return combine(left, sum(), (a, b) -> a == b ? 1 : 0);
            }
            if (take("!=")) {
                return combine(left, sum(), (a, b) -> a != b ? 1 : 0);
            }
            if (take("<")) {
                return combine(left, sum(), (a, b) -> a < b ? 1 : 0);
            }
            if (take(">")) {
                return combine(left, sum(), (a, b) -> a > b ? 1 : 0);
            }
            return left;
        }

        private Expression sum() throws ConfigException {
            Expression left = product();
            while (true) {
                if (take("+")) {
                    left = combine(left, product(), Double::sum);
                } else if (take("-")) {
                    left = combine(left, product(), (a, b) -> a - b);
                } else {
                    return left;
                }
            }
        }

        private Expression product() throws ConfigException {
            Expression left = unary();
            while (true) {
                if (take("*")) {
                    left = combine(left, unary(), (a, b) -> a * b);
                } else if (take("/")) {
                    left = combine(left, unary(), (a, b) -> b == 0 ? 0 : a / b);
                } else if (take("%")) {
                    left = combine(left, unary(), (a, b) -> b == 0 ? 0 : a % b);
                } else {
                    return left;
                }
            }
        }

        private Expression unary() throws ConfigException {
            if (take("-")) {
                Expression value = unary();
                return values -> -value.evaluate(values);
            }
            if (!text.startsWith("!=", position) && take("!")) {
                Expression value = unary();
                return values -> value.test(values) ? 0 : 1;
            }
            return atom();
        }

        private Expression atom() throws ConfigException {
            if (take("(")) {
                Expression inside = or();
                expect(")");
                return inside;
            }
            skipSpaces();
            int start = position;
            while (position < text.length() && isWordPart(text.charAt(position))) {
                position++;
            }
            if (start == position) {
                throw error(start < text.length() ? "unexpected \"" + text.charAt(start) + "\"" : "something is missing");
            }
            String word = text.substring(start, position).toLowerCase(Locale.ROOT);
            if (Character.isDigit(word.charAt(0)) || word.charAt(0) == '.') {
                return number(word);
            }
            return take("(") ? function(word) : variable(word);
        }

        private Expression number(String word) throws ConfigException {
            try {
                return constant(Double.parseDouble(word));
            } catch (NumberFormatException e) {
                throw error("\"" + word + "\" is not a number");
            }
        }

        private Expression variable(String word) throws ConfigException {
            if (word.equals("true") || word.equals("false")) {
                return constant(word.equals("true") ? 1 : 0);
            }
            if (!variables.contains(word)) {
                throw error("there is no variable \"" + word + "\", use one of " + variables.stream().sorted().toList());
            }
            return values -> values.applyAsDouble(word);
        }

        private Expression function(String name) throws ConfigException {
            List<Expression> arguments = new ArrayList<>();
            if (!take(")")) {
                do {
                    arguments.add(or());
                } while (take(","));
                expect(")");
            }
            return switch (name) {
                case "min" -> combine(argument(name, arguments, 0, 2), arguments.get(1), Math::min);
                case "max" -> combine(argument(name, arguments, 0, 2), arguments.get(1), Math::max);
                case "random" -> combine(argument(name, arguments, 0, 2), arguments.get(1),
                        (a, b) -> a < b ? ThreadLocalRandom.current().nextDouble(a, b) : a);
                case "round" -> rounded(argument(name, arguments, 0, 1), Math::rint);
                case "floor" -> rounded(argument(name, arguments, 0, 1), Math::floor);
                case "ceil" -> rounded(argument(name, arguments, 0, 1), Math::ceil);
                case "abs" -> rounded(argument(name, arguments, 0, 1), Math::abs);
                default -> throw error("there is no function \"" + name + "\"");
            };
        }

        private Expression argument(String name, List<Expression> arguments, int index, int count)
                throws ConfigException {
            if (arguments.size() != count) {
                throw error(name + " takes " + count + " values");
            }
            return arguments.get(index);
        }

        private static Expression rounded(Expression value, DoubleUnaryOperator operator) {
            return values -> operator.applyAsDouble(value.evaluate(values));
        }

        private static Expression combine(Expression left, Expression right, DoubleBinaryOperator operator) {
            return values -> operator.applyAsDouble(left.evaluate(values), right.evaluate(values));
        }

        private static boolean isWordPart(char character) {
            return character == '_' || character == '.'
                    || (character >= '0' && character <= '9')
                    || (character >= 'a' && character <= 'z')
                    || (character >= 'A' && character <= 'Z');
        }

        private boolean take(String symbol) {
            skipSpaces();
            if (text.startsWith(symbol, position)) {
                position += symbol.length();
                return true;
            }
            return false;
        }

        private void expect(String symbol) throws ConfigException {
            if (!take(symbol)) {
                throw error("expected \"" + symbol + "\"");
            }
        }

        private void skipSpaces() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }

        private ConfigException error(String problem) {
            return new ConfigException("\"" + text + "\", position " + (position + 1) + ": " + problem);
        }
    }
}
