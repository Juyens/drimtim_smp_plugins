package mcnet.plugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One server of an mcnet network.
 *
 * @param files   folder with the files kept in Git
 * @param runtime jar that starts the server
 * @param plugins pinned plugin jars
 * @param secrets placeholders to fill in
 */
record Network(Path files, PinnedJar runtime, List<PinnedJar> plugins, List<Secret> secrets) {

    /** A jar of server.json. The url is empty when the network has none. */
    record PinnedJar(String fileName, String sha256, String url) {}

    /** A placeholder of a file, whose path is relative to the files folder. */
    record Secret(String file, String env) {}

    static Network read(Path folder, String server) throws IOException {
        Path serverFolder = folder.resolve("servers").resolve(server);
        Path serverFile = serverFolder.resolve("server.json");
        if (!Files.exists(serverFile)) {
            throw new UpdateException("the network has no server named " + server);
        }
        try {
            JsonObject json = readJson(serverFile);
            List<PinnedJar> runtime = jars(json.getAsJsonArray("runtime"));
            if (runtime.isEmpty()) {
                throw new UpdateException("server.json has no runtime");
            }
            List<Secret> secrets = new ArrayList<>();
            for (Path manifest : FileTools.filesIn(folder.resolve("manifests").resolve(server))) {
                if (manifest.toString().endsWith(".json")) {
                    addSecrets(readJson(manifest), secrets);
                }
            }
            return new Network(
                    serverFolder.resolve("files"), runtime.getFirst(), jars(json.getAsJsonArray("plugins")), secrets);
        } catch (JsonParseException | IllegalStateException | NullPointerException e) {
            throw new IOException("the network has a file with an unexpected format", e);
        }
    }

    private static JsonObject readJson(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static List<PinnedJar> jars(JsonArray entries) throws UpdateException {
        List<PinnedJar> jars = new ArrayList<>();
        for (JsonElement element : entries) {
            JsonObject entry = element.getAsJsonObject();
            String path = entry.get("path").getAsString();
            String fileName = path.substring(path.lastIndexOf('/') + 1);
            if (!fileName.endsWith(".jar") || fileName.contains("\\") || fileName.contains(":")) {
                throw new UpdateException("not a valid jar name: " + path);
            }
            String url = entry.has("url") ? entry.get("url").getAsString() : "";
            jars.add(new PinnedJar(fileName, entry.get("sha256").getAsString(), url));
        }
        return jars;
    }

    private static void addSecrets(JsonObject manifest, List<Secret> secrets) {
        if (!manifest.has("secrets")) {
            return;
        }
        for (JsonElement element : manifest.getAsJsonArray("secrets")) {
            JsonObject entry = element.getAsJsonObject();
            secrets.add(new Secret(entry.get("file").getAsString(), entry.get("env").getAsString()));
        }
    }
}
