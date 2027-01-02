package dev.drimtim.smppack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/**
 * How long the last build of the pack took, which is the best guess for the next one. Whoever
 * builds it doesn't say how much is left.
 */
final class BuildTimes {

    private static final Duration FIRST_GUESS = Duration.ofSeconds(90);
    /** A server that was off in between makes a build look much longer than it was. */
    private static final Duration LONGEST = Duration.ofMinutes(15);

    private final Path file;

    BuildTimes(Path file) {
        this.file = file;
    }

    synchronized Duration expected() {
        try {
            return Duration.ofSeconds(Math.max(1, Long.parseLong(Files.readString(file).strip())));
        } catch (IOException | NumberFormatException _) {
            return FIRST_GUESS;
        }
    }

    synchronized void record(Instant changed, Instant built) throws IOException {
        Duration took = Duration.between(changed, built);
        if (took.isPositive() && took.compareTo(LONGEST) < 0) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, Long.toString(Math.max(1, took.toSeconds())));
        }
    }
}
