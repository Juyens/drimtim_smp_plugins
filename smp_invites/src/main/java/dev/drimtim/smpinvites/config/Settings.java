package dev.drimtim.smpinvites.config;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.bukkit.configuration.ConfigurationSection;

/** An immutable snapshot of config.yml. Reloading replaces the whole snapshot. */
public record Settings(Access access, Invites invites, Tree tree, DateTimeFormatter dateFormat) {

    private static final String DEFAULT_NAME_PATTERN = "^[A-Za-z0-9_]{3,16}$";
    private static final String DEFAULT_DATE_FORMAT = "dd/MM/yyyy HH:mm";

    public record Access(boolean enforce, boolean allowOperators, boolean exactNameCase) {
    }

    public record Invites(
            int defaultAmount,
            boolean refundOnRemove,
            Duration cooldown,
            boolean notifyInviter,
            Pattern namePattern) {
    }

    public record Tree(int depth, int pageSize, Symbols symbols) {
    }

    public record Symbols(String branch, String last, String vertical, String empty) {
    }

    /**
     * Reads the settings, replacing anything invalid with a safe value.
     *
     * @param warnings receives a description of each value that had to be replaced
     */
    public static Settings from(ConfigurationSection config, Consumer<String> warnings) {
        Reader reader = new Reader(config, warnings);
        return new Settings(
                new Access(
                        reader.bool("access.enforce", true),
                        reader.bool("access.allow-operators", true),
                        reader.bool("access.exact-name-case", true)),
                new Invites(
                        reader.integer("invites.default-amount", 3, 0, 1000),
                        reader.bool("invites.refund-on-remove", false),
                        Duration.ofSeconds(reader.integer("invites.cooldown-seconds", 2, 0, 3600)),
                        reader.bool("invites.notify-inviter", true),
                        reader.pattern("invites.name-pattern", DEFAULT_NAME_PATTERN)),
                new Tree(
                        reader.integer("tree.depth", 2, 1, 5),
                        reader.integer("tree.page-size", 15, 5, 50),
                        new Symbols(
                                reader.string("tree.symbols.branch", "├ "),
                                reader.string("tree.symbols.last", "└ "),
                                reader.string("tree.symbols.vertical", "│ "),
                                reader.string("tree.symbols.empty", "   "))),
                reader.dateFormat("date-format", DEFAULT_DATE_FORMAT));
    }

    private record Reader(ConfigurationSection config, Consumer<String> warnings) {

        boolean bool(String path, boolean fallback) {
            if (config.contains(path) && !config.isBoolean(path)) {
                warnings.accept(path + " must be true or false, using " + fallback);
                return fallback;
            }
            return config.getBoolean(path, fallback);
        }

        int integer(String path, int fallback, int min, int max) {
            if (config.contains(path) && !config.isInt(path)) {
                warnings.accept(path + " must be a whole number, using " + fallback);
                return fallback;
            }
            int value = config.getInt(path, fallback);
            int clamped = Math.clamp(value, min, max);
            if (clamped != value) {
                warnings.accept(path + " must be between " + min + " and " + max + ", using " + clamped);
            }
            return clamped;
        }

        String string(String path, String fallback) {
            String value = config.getString(path);
            return value == null ? fallback : value;
        }

        Pattern pattern(String path, String fallback) {
            try {
                return Pattern.compile(string(path, fallback));
            } catch (PatternSyntaxException e) {
                warnings.accept(path + " is not a valid regular expression, using " + fallback);
                return Pattern.compile(fallback);
            }
        }

        DateTimeFormatter dateFormat(String path, String fallback) {
            try {
                DateTimeFormatter format = formatter(string(path, fallback));
                // Some patterns parse but can't print a date, so find out now.
                format.format(Instant.EPOCH);
                return format;
            } catch (IllegalArgumentException | DateTimeException e) {
                warnings.accept(path + " is not a valid date format, using " + fallback);
                return formatter(fallback);
            }
        }

        private static DateTimeFormatter formatter(String pattern) {
            return DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault());
        }
    }
}
