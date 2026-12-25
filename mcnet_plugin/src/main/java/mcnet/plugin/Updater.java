package mcnet.plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Downloads the network and leaves its changes ready for the next start. */
final class Updater {
    /**
     * What an update left ready.
     *
     * @param jars       plugin jars to install or replace
     * @param files      configuration files to replace
     * @param newRuntime name of the server jar the network asks for, or empty if it is the running one
     */
    record Result(List<String> jars, List<String> files, String newRuntime) {
        boolean hasChanges() {
            return !jars.isEmpty() || !files.isEmpty();
        }
    }

    private final Path root;
    private final Path plugins;
    private final Path workFolder;
    private final Staging staging;

    Updater(Path root, Path dataFolder, Path updateFolder) {
        this.root = root;
        this.plugins = root.resolve("plugins");
        this.workFolder = dataFolder.resolve("work");
        this.staging = new Staging(root, dataFolder, updateFolder);
    }

    Result update(Settings settings) throws IOException, InterruptedException {
        settings.validate();
        FileTools.deleteFolder(workFolder);
        try (Downloads downloads = new Downloads()) {
            Path archive = workFolder.resolve("network.zip");
            downloads.fetch(
                    "https://github.com/" + settings.repo() + "/archive/" + settings.ref() + ".zip", archive);
            Path networkFolder = workFolder.resolve("network");
            String version;
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                // GitHub writes the commit in the comment of the archive.
                version = settings.repo() + " " + settings.server() + " " + zip.getComment();
                FileTools.unzip(zip, networkFolder);
            }
            Network network = Network.read(onlyFolderIn(networkFolder), settings.server());
            String newRuntime = newRuntime(network.runtime());
            if (version.equals(staging.version())) {
                return new Result(List.of(), List.of(), newRuntime);
            }
            List<Path> jars = downloadJars(network, downloads);
            List<String> jarNames =
                    jars.stream().map(jar -> jar.getFileName().toString()).toList();
            staging.clear();
            Map<String, String> hashes = hashFiles(network);
            List<String> files = stageFiles(network, hashes);
            installJars(jars);
            staging.finish(version, hashes);
            return new Result(jarNames, files, newRuntime);
        } finally {
            FileTools.deleteFolder(workFolder);
        }
    }

    void applyServerFiles() throws IOException {
        staging.applyServerFiles();
    }

    private static Path onlyFolderIn(Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(Files::isDirectory)
                    .findFirst()
                    .orElseThrow(() -> new UpdateException("the download from GitHub is empty"));
        }
    }

    private static String newRuntime(Network.PinnedJar pinned) throws IOException {
        Path running = Path.of(System.getProperty("java.class.path"));
        boolean same = Files.isRegularFile(running) && FileTools.sha256(running).equals(pinned.sha256());
        return same ? "" : pinned.fileName();
    }

    private List<Path> downloadJars(Network network, Downloads downloads) throws IOException, InterruptedException {
        PluginJars installed = PluginJars.in(plugins);
        List<Path> jars = new ArrayList<>();
        for (Network.PinnedJar pinned : network.plugins()) {
            if (installed.hashes().contains(pinned.sha256())) {
                continue;
            }
            if (pinned.url().isEmpty()) {
                throw new UpdateException(pinned.fileName() + " has no url in server.json");
            }
            Path jar = workFolder.resolve("jars").resolve(pinned.fileName());
            downloads.fetch(pinned.url(), jar);
            if (!FileTools.sha256(jar).equals(pinned.sha256())) {
                throw new UpdateException(pinned.fileName() + " does not match the hash in server.json");
            }
            boolean isNew = !installed.names().contains(PluginJars.nameOf(jar));
            if (isNew && Files.exists(plugins.resolve(pinned.fileName()))) {
                throw new UpdateException("plugins/" + pinned.fileName() + " already exists and is another plugin");
            }
            jars.add(jar);
        }
        return jars;
    }

    private static Map<String, String> hashFiles(Network network) throws IOException {
        Map<String, String> hashes = new TreeMap<>();
        for (Path source : FileTools.filesIn(network.files())) {
            String file = network.files().relativize(source).toString().replace('\\', '/');
            if (!file.equals(".gitignore")) {
                hashes.put(file, FileTools.sha256(source));
            }
        }
        return hashes;
    }

    /** Skips the files that are the same in the network since the last update, to keep what changed in the game. */
    private List<String> stageFiles(Network network, Map<String, String> hashes) throws IOException {
        Map<String, String> applied = staging.appliedHashes();
        Secrets secrets = new Secrets(network.secrets(), Secrets.readEnv(root.resolve(".env")));
        List<String> changed = new ArrayList<>();
        for (Map.Entry<String, String> entry : hashes.entrySet()) {
            String file = entry.getKey();
            if (entry.getValue().equals(applied.get(file))) {
                continue;
            }
            byte[] content = Files.readAllBytes(network.files().resolve(file));
            if (secrets.hasSecrets(file)) {
                content = secrets.fillIn(file, new String(content, StandardCharsets.UTF_8))
                        .getBytes(StandardCharsets.UTF_8);
            }
            if (!isCurrent(file, content)) {
                staging.addFile(file, content);
                changed.add(file);
            }
        }
        return changed;
    }

    private boolean isCurrent(String file, byte[] content) throws IOException {
        Path current = root.resolve(file);
        if (!Files.exists(current)) {
            return false;
        }
        if (file.equals(ServerProperties.FILE)) {
            String text = Files.readString(current);
            return ServerProperties.sameValues(
                    ServerProperties.merge(new String(content, StandardCharsets.UTF_8), text), text);
        }
        return Arrays.equals(Files.readAllBytes(current), content);
    }

    /** Paper only takes from the update folder the plugins it already has, so the new ones go straight in. */
    private void installJars(List<Path> jars) throws IOException {
        PluginJars installed = PluginJars.in(plugins);
        List<Path> replacements = new ArrayList<>();
        for (Path jar : jars) {
            if (installed.names().contains(PluginJars.nameOf(jar))) {
                replacements.add(jar);
            } else {
                Files.move(jar, plugins.resolve(jar.getFileName()));
            }
        }
        staging.addJars(replacements);
    }
}
