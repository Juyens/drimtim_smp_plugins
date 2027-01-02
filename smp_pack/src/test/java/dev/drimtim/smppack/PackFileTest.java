package dev.drimtim.smppack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackFileTest {

    private static final String URL = "http://%host%:%port%/rspm-pack/%hash%.zip";
    private static final String SHA1_OF_ONE = "fe05bcdcdc4928012781a5f1a2a77cbb5398e106";
    private static final String SHA1_OF_TWO = "ad782ecdac770fc6eb9a62e44f90873fb97fb26b";

    private final Set<String> served = ConcurrentHashMap.newKeySet();
    @TempDir
    private Path folder;
    private HttpServer server;
    private Path file;
    private Path source;
    private PackFile pack;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(served.contains(exchange.getRequestURI().getPath()) ? 200 : 404, -1);
            exchange.close();
        });
        server.start();
        file = folder.resolve("pack.zip");
        source = folder.resolve("source.zip");
        pack = new PackFile(file, URL, List.of(new PackSource(source, "assets/own/")));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String readyHash() throws InterruptedException {
        return pack.readyHash(server.getAddress().getPort());
    }

    @Test
    void usesTheAddressOfThePlayer() {
        assertEquals("http://play.example.com:25565/rspm-pack/abc.zip", pack.url("play.example.com", 25565, "abc"));
        assertEquals("http://[::1]:25565/rspm-pack/abc.zip", pack.url("::1", 25565, "abc"));
    }

    @Test
    void isNotReadyUntilItIsBuiltAndServed() throws Exception {
        assertNull(readyHash());
        Files.writeString(file, "one");
        assertNull(readyHash());
        served.add("/rspm-pack/" + SHA1_OF_ONE + ".zip");
        assertEquals(SHA1_OF_ONE, readyHash());
    }

    @Test
    void followsTheFileWhenItChanges() throws Exception {
        Files.writeString(file, "one");
        served.add("/rspm-pack/" + SHA1_OF_ONE + ".zip");
        assertEquals(SHA1_OF_ONE, readyHash());

        Files.writeString(file, "two");
        Files.setLastModifiedTime(file, FileTime.fromMillis(1));
        assertNull(readyHash());
        served.add("/rspm-pack/" + SHA1_OF_TWO + ".zip");
        assertEquals(SHA1_OF_TWO, readyHash());
    }

    @Test
    void isOutdatedUntilItHasTheChangesOfItsSources() throws Exception {
        zip(source, Map.of("assets/own/font.json", "new", "pack.mcmeta", "own"));
        assertFalse(pack.isCurrent());
        zip(file, Map.of("assets/own/font.json", "old", "pack.mcmeta", "merged"));
        assertFalse(pack.isCurrent());
        zip(file, Map.of("assets/own/font.json", "new", "pack.mcmeta", "merged", "assets/other/a.png", "x"));
        Files.setLastModifiedTime(file, FileTime.fromMillis(1));
        assertTrue(pack.isCurrent());
    }

    @Test
    void isOutdatedWhileItIsBeingWritten() throws Exception {
        zip(source, Map.of("assets/own/font.json", "new"));
        Files.writeString(file, "half a zip");
        assertFalse(pack.isCurrent());
    }

    @Test
    void sourceThatDoesNotExistIsNotWaitedFor() {
        assertTrue(pack.isCurrent());
    }

    private static void zip(Path file, Map<String, String> contents) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> entry : contents.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
    }
}
