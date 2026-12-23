package mcnet.plugin;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Downloads files over https. */
final class Downloads implements AutoCloseable {
    private static final int TIMEOUT_SECONDS = 120;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    void fetch(String url, Path target) throws IOException, InterruptedException {
        if (!url.startsWith("https://")) {
            throw new UpdateException("only https downloads are allowed: " + url);
        }
        Files.createDirectories(target.getParent());
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "mcnet-plugin")
                .build();
        try {
            // HttpRequest.timeout does not cover the body, so the limit goes on the whole exchange.
            HttpResponse<Path> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofFile(target))
                    .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (response.statusCode() != 200) {
                throw new UpdateException("status " + response.statusCode() + " for " + url);
            }
        } catch (TimeoutException e) {
            throw new IOException("took more than " + TIMEOUT_SECONDS + " seconds: " + url, e);
        } catch (ExecutionException e) {
            throw new IOException("could not download " + url + ": " + e.getCause(), e);
        }
    }

    @Override
    public void close() {
        client.shutdownNow();
    }
}
