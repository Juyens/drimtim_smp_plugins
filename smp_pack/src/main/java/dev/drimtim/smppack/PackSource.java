package dev.drimtim.smppack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The pack of a plugin, which another one puts inside the pack that players download.
 *
 * @param file the pack of the plugin
 * @param folder what to look at inside it. Only files that no other plugin changes, such as the ones
 *     in its own namespace, since the rest can be different once the packs are merged
 */
record PackSource(Path file, String folder) {

    /** Whether the built pack has what this one has now. A plugin without a pack asks for nothing. */
    boolean isIn(Path built) throws IOException {
        if (Files.notExists(file)) {
            return true;
        }
        try (ZipFile source = new ZipFile(file.toFile()); ZipFile merged = new ZipFile(built.toFile())) {
            Enumeration<? extends ZipEntry> entries = source.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(folder)) {
                    continue;
                }
                ZipEntry copy = merged.getEntry(entry.getName());
                if (copy == null || copy.getCrc() != entry.getCrc() || copy.getSize() != entry.getSize()) {
                    return false;
                }
            }
            return true;
        }
    }
}
