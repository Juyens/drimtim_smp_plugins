package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildProgressTest {

    private static final int FILES = 100;

    @TempDir
    private Path root;
    private Path pack;
    private Path folder;
    private Path saved;
    private BuildProgress progress;

    @BeforeEach
    void start() throws IOException {
        pack = root.resolve("pack.zip");
        folder = Files.createDirectory(root.resolve("pack"));
        saved = root.resolve("own/seconds.txt");
        zip(1);
        progress = new BuildProgress(pack, saved);
    }

    @Test
    void usesTheLastBuildUntilTheCopyStarts() throws IOException {
        assertEquals(89, left(0));
        assertEquals(79, left(10));
    }

    @Test
    void halfwayItKnowsWhatIsLeft() throws IOException {
        sample(8);
        sample(9);
        copied(1);
        sample(10);
        copied(51);
        // By speed 20 seconds, by the last build 25, and then the rest of the work.
        assertEquals(22 + 28, left(30), 2);
    }

    @Test
    void learnsFromEveryBuild() throws IOException {
        sample(9);
        copied(1);
        sample(10);
        copied(FILES);
        sample(30);
        assertEquals(15, left(30), 1);
        zip(2);
        sample(40);
        assertEquals("10 20 10", Files.readString(saved));
        assertEquals(40, new BuildProgress(pack, saved).left(at(0), at(0)).toSeconds());
    }

    @Test
    void ignoresWhatAnInterruptedBuildLeft() throws IOException {
        copied(80);
        progress = new BuildProgress(pack, saved);
        assertEquals(89, left(0));
        clear();
        sample(1);
        assertEquals(84, left(5));
    }

    @Test
    void nonsenseInTheFileIsIgnored() throws IOException {
        Files.createDirectories(saved.getParent());
        Files.writeString(saved, "90");
        assertEquals(89, new BuildProgress(pack, saved).left(at(0), at(0)).toSeconds());
    }

    private static Instant at(int second) {
        return Instant.ofEpochSecond(1_000_000 + second);
    }

    private void sample(int second) throws IOException {
        progress.sample(at(0), at(second));
    }

    private long left(int second) throws IOException {
        sample(second);
        return progress.left(at(0), at(second)).toSeconds();
    }

    private void copied(int files) throws IOException {
        for (int i = 0; i < files; i++) {
            Files.writeString(folder.resolve(i + ".json"), "{}");
        }
    }

    private void clear() throws IOException {
        for (int i = 0; i < FILES; i++) {
            Files.deleteIfExists(folder.resolve(i + ".json"));
        }
    }

    private void zip(int modified) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(pack))) {
            for (int i = 0; i < FILES; i++) {
                zip.putNextEntry(new ZipEntry(i + ".json"));
            }
        }
        Files.setLastModifiedTime(pack, FileTime.fromMillis(modified * 10_000L));
    }
}
