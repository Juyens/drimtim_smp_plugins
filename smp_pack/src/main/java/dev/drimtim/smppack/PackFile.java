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
import java.util.HexFormat;
import org.jspecify.annotations.Nullable;

/**
 * The pack that another plugin builds and serves.
 *
 * <p>Its address changes with its content, so nothing has to be edited when a texture changes. Safe
 * to use from any thread.
 */
final class PackFile {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Path file;
    private final String url;
    private @Nullable FileTime hashedAt;
    private String hash = "";
    private String servedHash = "";

    /**
     * @param file the built pack
     * @param url where it is served, with {@code %host%}, {@code %port%} and {@code %hash%}
     */
    PackFile(Path file, String url) {
        this.file = file;
        this.url = url;
    }

    String url(String host, int port, String hash) {
        // IPv6 addresses only work in an URL between brackets.
        String safeHost = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return url.replace("%host%", safeHost).replace("%port%", String.valueOf(port)).replace("%hash%", hash);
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
