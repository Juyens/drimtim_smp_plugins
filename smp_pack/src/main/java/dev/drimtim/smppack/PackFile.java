package dev.drimtim.smppack;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The pack that another plugin builds and serves.
 *
 * <p>Its address changes with its content, so nothing has to be edited when a texture changes. Safe
 * to use from any thread.
 */
final class PackFile {

    private static final FileTime NEVER = FileTime.fromMillis(0);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Path file;
    private final String url;
    private final List<PackSource> sources;
    private @Nullable FileTime hashedAt;
    private List<FileTime> comparedAt = List.of();
    private boolean current;
    private String hash = "";
    private String servedHash = "";

    /**
     * @param file the built pack
     * @param url where it is served, with {@code %host%}, {@code %port%} and {@code %hash%}
     * @param sources the packs it is built from that have to be in it
     */
    PackFile(Path file, String url, List<PackSource> sources) {
        this.file = file;
        this.url = url;
        this.sources = List.copyOf(sources);
    }

    String url(String host, int port, String hash) {
        // IPv6 addresses only work in an URL between brackets.
        String safeHost = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return url.replace("%host%", safeHost).replace("%port%", String.valueOf(port)).replace("%hash%", hash);
    }

    /**
     * Whether the pack was built after the last change in its sources. Until then players would
     * get the previous one, and see wrong images wherever a plugin already uses the new ones.
     */
    synchronized boolean isCurrent() {
        try {
            // Opening the packs only after a change keeps them free for whoever writes them.
            List<FileTime> modified = new ArrayList<>();
            for (PackSource source : sources) {
                modified.add(Files.exists(source.file()) ? Files.getLastModifiedTime(source.file()) : NEVER);
            }
            modified.add(Files.exists(file) ? Files.getLastModifiedTime(file) : NEVER);
            if (!modified.equals(comparedAt)) {
                current = false;
                comparedAt = modified;
                current = hasItsSources();
            }
            return current;
        } catch (IOException _) {
            // Missing, or still being written, which changes its time again when it is done.
            return false;
        }
    }

    /** When the newest of its sources changed. */
    Instant changedAt() throws IOException {
        Instant newest = Instant.EPOCH;
        for (PackSource source : sources) {
            if (Files.exists(source.file())) {
                Instant changed = Files.getLastModifiedTime(source.file()).toInstant();
                newest = changed.isAfter(newest) ? changed : newest;
            }
        }
        return newest;
    }

    Instant builtAt() throws IOException {
        return Files.getLastModifiedTime(file).toInstant();
    }

    private boolean hasItsSources() throws IOException {
        for (PackSource source : sources) {
            if (!source.isIn(file)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The SHA-1 of the pack once it can be downloaded from this server, or null while it is being
     * built. Waiting for it avoids sending players to a pack that is not there yet.
     */
    synchronized @Nullable String readyHash(int port) throws InterruptedException {
        try {
            FileTime modified = Files.getLastModifiedTime(file);
            if (!modified.equals(hashedAt)) {
                hash = sha1(Files.readAllBytes(file));
                hashedAt = modified;
            }
            if (!hash.equals(servedHash)) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url("127.0.0.1", port, hash)))
                        .timeout(Duration.ofSeconds(10)).build();
                if (http.send(request, BodyHandlers.discarding()).statusCode() != 200) {
                    return null;
                }
                servedHash = hash;
            }
            return hash;
        } catch (IOException _) {
            return null;
        }
    }

    private static String sha1(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
