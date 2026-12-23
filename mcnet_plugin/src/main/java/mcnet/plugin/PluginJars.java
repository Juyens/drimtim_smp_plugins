package mcnet.plugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import org.bukkit.configuration.file.YamlConfiguration;

/** The plugin jars in a folder. */
record PluginJars(Set<String> names, Set<String> hashes) {

    static PluginJars in(Path folder) throws IOException {
        Set<String> names = new HashSet<>();
        Set<String> hashes = new HashSet<>();
        List<Path> jars;
        try (Stream<Path> files = Files.list(folder)) {
            jars = files.filter(file -> file.toString().endsWith(".jar")).toList();
        }
        for (Path jar : jars) {
            hashes.add(FileTools.sha256(jar));
            try {
                names.add(nameOf(jar));
            } catch (ZipException | UpdateException e) {
                // Paper skips broken jars and jars without a descriptor too.
                continue;
            }
        }
        return new PluginJars(names, hashes);
    }

    /** The name Paper gives to the plugin, which is the one it uses to match the update folder. */
    static String nameOf(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (String descriptor : List.of("paper-plugin.yml", "plugin.yml")) {
                ZipEntry entry = zip.getEntry(descriptor);
                if (entry == null) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry);
                        Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    String name = YamlConfiguration.loadConfiguration(reader).getString("name");
                    if (name != null) {
                        return name;
                    }
                }
            }
        }
        throw new UpdateException(jar.getFileName() + " is not a Paper plugin");
    }
}
