package mcnet.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateFilesTest {
    @TempDir
    Path folder;

    @Test
    void hostKeepsItsPortAndNetworkSetsTheRest() throws IOException {
        String merged = ServerProperties.merge(
                "motd=New \\u00a7c$1\nserver-ip=\nserver-port=25565\n",
                "server-port=31234\nmotd=Old\nserver-ip=0.0.0.0\n");
        assertEquals("motd=New \\u00a7c$1\nserver-ip=0.0.0.0\nserver-port=31234\n", merged);
    }

    @Test
    void commentsAndOrderDoNotCountAsChanges() throws IOException {
        assertTrue(ServerProperties.sameValues("#Monday\na=1\nb=2", "#Friday\nb=2\na=1"));
        assertFalse(ServerProperties.sameValues("a=1", "a=2"));
    }

    @Test
    void envSupportsCommentsQuotesAndExport() throws IOException {
        Path env = Files.writeString(folder.resolve(".env"), "# note\n\nA=1\nexport B=\"two\"\nC='x=y'\n");
        assertEquals(Map.of("A", "1", "B", "two", "C", "x=y"), Secrets.readEnv(env));
    }

    @Test
    void secretsAreFilledInOnlyInTheirFile() throws IOException {
        Secrets secrets = new Secrets(List.of(new Network.Secret("a.yml", "KEY")), Map.of("KEY", "abc"));
        assertEquals("key: abc", secrets.fillIn("a.yml", "key: ${KEY}"));
        assertEquals("key: ${KEY}", secrets.fillIn("b.yml", "key: ${KEY}"));
    }

    @Test
    void missingOrUnsafeSecretsStopTheUpdate() {
        List<Network.Secret> declared = List.of(new Network.Secret("a.yml", "KEY"));
        Secrets missing = new Secrets(declared, Map.of());
        Secrets unsafe = new Secrets(declared, Map.of("KEY", "a: b"));
        assertThrows(UpdateException.class, () -> missing.fillIn("a.yml", "${KEY}"));
        assertThrows(UpdateException.class, () -> unsafe.fillIn("a.yml", "${KEY}"));
    }

    @Test
    void archivesCannotWriteOutsideTheirFolder() throws IOException {
        Path archive = folder.resolve("bad.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("../outside.txt"));
        }
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            assertThrows(UpdateException.class, () -> FileTools.unzip(zip, folder.resolve("out")));
        }
        assertFalse(Files.exists(folder.resolve("outside.txt")));
    }

    @Test
    void stagedFilesWaitUntilTheyAreFinished() throws IOException {
        Staging staging = new Staging(folder, folder.resolve("data"), folder.resolve("update"));
        staging.addFile("config/a.yml", "new".getBytes(StandardCharsets.UTF_8));
        assertEquals(-1, staging.apply());
        staging.finish("v1", Map.of("config/a.yml", "abc"));
        assertEquals(1, staging.apply());
        assertEquals("new", Files.readString(folder.resolve("config/a.yml")));
        assertEquals("v1", staging.version());
        assertEquals(Map.of("config/a.yml", "abc"), staging.appliedHashes());
        assertEquals(-1, staging.apply());
    }

    @Test
    void serverFilesAreReplacedBeforeTheOthers() throws IOException {
        Staging staging = new Staging(folder, folder.resolve("data"), folder.resolve("update"));
        staging.addFile("bukkit.yml", "new".getBytes(StandardCharsets.UTF_8));
        staging.addFile("config/a.yml", "new".getBytes(StandardCharsets.UTF_8));
        staging.finish("v1", Map.of("config/a.yml", "abc"));
        staging.applyServerFiles();
        assertTrue(Files.exists(folder.resolve("bukkit.yml")));
        assertFalse(Files.exists(folder.resolve("config/a.yml")));
        assertEquals(1, staging.apply());
        assertTrue(Files.exists(folder.resolve("config/a.yml")));
    }

    @Test
    void clearingForgetsTheJarsThatWereWaiting() throws IOException {
        Path update = folder.resolve("update");
        Staging staging = new Staging(folder, folder.resolve("data"), update);
        Path jar = Files.writeString(folder.resolve("a.jar"), "new");
        staging.addJars(List.of(jar));
        Files.writeString(update.resolve("manual.jar"), "mine");
        assertTrue(Files.exists(update.resolve("a.jar")));
        staging.clear();
        assertFalse(Files.exists(update.resolve("a.jar")));
        assertTrue(Files.exists(update.resolve("manual.jar")));
    }

    @Test
    void settingsCannotLeaveTheRepository() {
        assertThrows(UpdateException.class, () -> new Settings("a/b", "../../x", "s").validate());
        assertThrows(UpdateException.class, () -> new Settings("a/b", "main", "../s").validate());
        assertThrows(UpdateException.class, () -> new Settings("a", "main", "s").validate());
    }
}
