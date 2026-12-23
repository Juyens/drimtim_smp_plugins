package mcnet.plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Changes that wait for the next start.
 *
 * <p>Configuration files cannot be replaced while the server runs: plugins read them only once, and some write them
 * again when the server stops.
 */
final class Staging {
    private final Path root;
    private final Path updateFolder;
    private final Path folder;
    private final Path files;
    private final Path jars;
    // The version of the network, and then the hash and path of each of its files.
    private final Path marker;
    private final Path applied;

    Staging(Path root, Path dataFolder, Path updateFolder) {
        this.root = root;
        this.updateFolder = updateFolder;
        this.folder = dataFolder.resolve("staged");
        this.files = folder.resolve("files");
        this.jars = folder.resolve("jars.txt");
        this.marker = folder.resolve("network.txt");
        this.applied = dataFolder.resolve("network.txt");
    }

    /** The version that the server has, or will have after the next start. */
    String version() throws IOException {
        for (Path file : List.of(marker, applied)) {
            if (Files.exists(file)) {
                return Files.readAllLines(file).getFirst();
            }
        }
        return "";
    }

    /** The hashes that the files of the network had in the last applied update, by path. */
    Map<String, String> appliedHashes() throws IOException {
        Map<String, String> hashes = new HashMap<>();
        if (Files.exists(applied)) {
            for (String line : Files.readAllLines(applied).stream().skip(1).toList()) {
                String[] parts = line.split(" ", 2);
                hashes.put(parts[1], parts[0]);
            }
        }
        return hashes;
    }

    /** Forgets a previous update that was not applied, with its jars. */
    void clear() throws IOException {
        Files.deleteIfExists(marker);
        if (Files.exists(jars)) {
            for (String jar : Files.readAllLines(jars)) {
                Files.deleteIfExists(updateFolder.resolve(jar));
            }
        }
        FileTools.deleteFolder(folder);
    }

    void addFile(String file, byte[] content) throws IOException {
        Path target = files.resolve(file);
        Files.createDirectories(target.getParent());
        Files.write(target, content);
    }

    /** Leaves in the update folder the new version of plugins that are already installed. */
    void addJars(List<Path> newJars) throws IOException {
        Files.createDirectories(folder);
        Files.createDirectories(updateFolder);
        Files.write(jars, newJars.stream().map(jar -> jar.getFileName().toString()).toList());
        for (Path jar : newJars) {
            Files.move(jar, updateFolder.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Until this call, the next start ignores the staged files. */
    void finish(String version, Map<String, String> hashes) throws IOException {
        Files.createDirectories(folder);
        List<String> lines = new ArrayList<>();
        lines.add(version);
        hashes.forEach((file, hash) -> lines.add(hash + " " + file));
        Files.write(marker, lines);
    }

    /**
     * Puts in place the files next to the server jar, such as server.properties and bukkit.yml.
     *
     * <p>The server reads them before any plugin can act, so this has to happen while it stops.
     */
    void applyServerFiles() throws IOException {
        if (!Files.exists(marker)) {
            return;
        }
        for (Path source : FileTools.filesIn(files)) {
            if (source.getParent().equals(files)) {
                applyFile(source);
                Files.delete(source);
            }
        }
    }

    /** Puts the staged files in place and returns how many there were, or -1 if nothing was waiting. */
    int apply() throws IOException {
        if (!Files.exists(marker)) {
            return -1;
        }
        List<Path> staged = FileTools.filesIn(files);
        for (Path source : staged) {
            applyFile(source);
        }
        Files.move(marker, applied, StandardCopyOption.REPLACE_EXISTING);
        FileTools.deleteFolder(folder);
        return staged.size();
    }

    private void applyFile(Path source) throws IOException {
        Path relative = files.relativize(source);
        Path target = root.resolve(relative);
        Files.createDirectories(target.toAbsolutePath().getParent());
        if (relative.toString().equals(ServerProperties.FILE) && Files.exists(target)) {
            Files.writeString(target, ServerProperties.merge(Files.readString(source), Files.readString(target)));
        } else {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
