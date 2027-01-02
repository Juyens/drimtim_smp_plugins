package dev.drimtim.smppack;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.zip.ZipFile;
import org.jspecify.annotations.Nullable;

/**
 * How much is left until the pack is built. ResourcePackManager doesn't say it, but it copies every
 * file to a folder next to the pack, which takes most of the time and can be counted. What comes
 * before and after is guessed from the last build.
 */
final class BuildProgress {

    /** Seconds until the files start being copied, copying them, and from then until the pack is built. */
    record Phases(double before, double copying, double after) {}

    static final Phases FIRST_GUESS = new Phases(14, 45, 30);
    /** With fewer files than this, the speed is not reliable yet. */
    private static final double ENOUGH = 0.05;
    /** The copy can end with a few files less than the last pack had. */
    private static final double ALMOST_ALL = 0.9;
    private static final Duration QUIET = Duration.ofSeconds(4);

    private final Path pack;
    private final Path folder;
    private final Path saved;
    private Phases last;
    private @Nullable FileTime packTime;
    private int total;

    /** Less than zero until the first look, which can find what an interrupted build left. */
    private int files = -1;
    private int filesAtStart;
    private @Nullable Instant copyStart;
    private @Nullable Instant lastGrowth;
    private @Nullable Instant copyEnd;

    /**
     * @param pack the built pack. The files are copied to a folder with its name
     * @param saved where the times of the last build are kept
     */
    BuildProgress(Path pack, Path saved) {
        this.pack = pack;
        this.folder = pack.resolveSibling(pack.getFileName().toString().replaceFirst("\\.zip$", ""));
        this.saved = saved;
        this.last = load();
    }

    /**
     * Looks at the files. It has to run every second, also when nobody waits, or the speed and the
     * times of the build would not be known.
     *
     * @param began when this build was asked for
     */
    synchronized void sample(Instant began, Instant now) throws IOException {
        FileTime time = Files.exists(pack) ? Files.getLastModifiedTime(pack) : null;
        if (time != null && !time.equals(packTime)) {
            int entries;
            try (ZipFile zip = new ZipFile(pack.toFile())) {
                entries = zip.size();
            }
            total = entries;
            boolean first = packTime == null;
            packTime = time;
            if (!first) {
                built(began, now);
            }
        }
        int counted = folder.equals(pack) ? 0 : count(folder);
        if (counted < files / 2) {
            // What an interrupted build left was deleted, or this one is over.
            forget();
        } else if (counted > files && files >= 0) {
            if (copyStart == null) {
                copyStart = now;
                filesAtStart = files;
            }
            lastGrowth = now;
        }
        files = counted;
        if (copyEnd == null && lastGrowth != null && total > 0
                && (files >= total || files >= total * ALMOST_ALL && since(lastGrowth, now) >= QUIET.toSeconds())) {
            copyEnd = lastGrowth;
        }
    }

    /** Zero when it should have finished already. */
    synchronized Duration left(Instant began, Instant now) {
        double left;
        if (copyStart == null) {
            left = last.before() + last.copying() + last.after() - since(began, now);
        } else if (copyEnd == null) {
            int copied = files - filesAtStart;
            double rest = Math.max(0, last.copying() - since(copyStart, now));
            if (total > 0 && copied >= total * ENOUGH) {
                // Some folders are slower than others, so the speed until now counts more and more.
                double bySpeed = Math.max(0, total - files) * since(copyStart, now) / copied;
                double done = Math.min(1, (double) files / total);
                rest = bySpeed * done + rest * (1 - done);
            }
            left = rest + after(since(copyStart, now) + rest);
        } else {
            left = after(since(copyStart, copyEnd)) - since(copyEnd, now);
        }
        return Duration.ofMillis((long) (Math.max(0, left) * 1000));
    }

    /** A slower copy than the last time means that the rest will be slower too. */
    private double after(double copying) {
        return last.after() * Math.clamp(copying / last.copying(), 0.5, 2);
    }

    private void built(Instant began, Instant now) throws IOException {
        // A build that was already going when the server started looking would seem too short.
        if (copyStart != null && copyEnd != null && filesAtStart < total * ENOUGH) {
            last = new Phases(
                    Math.max(1, since(began, copyStart)), Math.max(1, since(copyStart, copyEnd)), Math.max(1, since(copyEnd, now)));
            Files.createDirectories(saved.getParent());
            Files.writeString(saved, "%d %d %d".formatted(
                    Math.round(last.before()), Math.round(last.copying()), Math.round(last.after())));
        }
        forget();
    }

    private void forget() {
        copyStart = null;
        lastGrowth = null;
        copyEnd = null;
    }

    private Phases load() {
        try {
            double[] seconds = Arrays.stream(Files.readString(saved).strip().split(" "))
                    .mapToDouble(Double::parseDouble).filter(value -> value >= 1 && value < 3600).toArray();
            return seconds.length == 3 ? new Phases(seconds[0], seconds[1], seconds[2]) : FIRST_GUESS;
        } catch (IOException | NumberFormatException _) {
            return FIRST_GUESS;
        }
    }

    private static double since(Instant start, Instant end) {
        return Duration.between(start, end).toMillis() / 1000.0;
    }

    /** The folder changes while it is being counted, so what disappears is skipped. */
    private static int count(Path folder) throws IOException {
        int[] files = {0};
        try {
            Files.walkFileTree(folder, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    files[0]++;
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (NoSuchFileException _) {
            return files[0];
        }
        return files[0];
    }
}
