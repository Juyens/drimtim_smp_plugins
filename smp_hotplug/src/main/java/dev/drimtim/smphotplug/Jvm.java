package dev.drimtim.smphotplug;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Predicate;

/** What the plugin needs from the JVM itself, through the native library in the jar. */
final class Jvm {

    private Jvm() {}

    /** Loads the library. Each load uses its own copy, since a file can only be loaded once. */
    static void load(Path folder) throws IOException {
        String name = libraryName(System.getProperty("os.name"), System.getProperty("os.arch"));
        Files.createDirectories(folder);
        try (var old = Files.list(folder)) {
            for (Path file : old.toList()) {
                try {
                    Files.delete(file);
                } catch (IOException e) {
                    // Windows keeps the copy of a running server locked.
                }
            }
        }
        try (InputStream library = Jvm.class.getResourceAsStream("/native/" + name)) {
            if (library == null) {
                throw new IOException("there is no native library for " + name);
            }
            Path copy = folder.resolve(System.nanoTime() + name.substring(name.lastIndexOf('.')));
            Files.copy(library, copy, StandardCopyOption.REPLACE_EXISTING);
            System.load(copy.toAbsolutePath().toString());
        } catch (UnsatisfiedLinkError e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    static String libraryName(String os, String arch) {
        boolean windows = os.toLowerCase(Locale.ROOT).startsWith("windows");
        String cpu = switch (arch.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> arch;
        };
        return windows ? "windows-" + cpu + "/hotplug.dll" : os.toLowerCase(Locale.ROOT) + "-" + cpu + "/libhotplug.so";
    }

    static native MethodHandles.Lookup trustedLookup();

    static native Class<?>[] loadedClasses();

    /** The classes a loader's code has asked for, including those of other plugins. */
    static native Class<?>[] usedClasses(ClassLoader loader);

    /** The JVM's names for the types of a class's own fields, without loading them. */
    static native String[] fieldTypes(Class<?> type);

    /** The classes whose code the thread has on its stack. */
    static native Class<?>[] runningClasses(Thread thread);

    static native boolean stop(Thread thread, Throwable error);

    static native void collectGarbage();

    /** Every object of exactly these classes. It pauses the server while it looks. */
    static native Object[] instances(Class<?>[] types);

    /** Every object of a class that the filter takes. */
    static Object[] instances(Predicate<Class<?>> filter) {
        return instances(Arrays.stream(loadedClasses())
                .filter(type -> !type.isArray() && !type.isInterface())
                .filter(filter)
                .toArray(Class<?>[]::new));
    }
}
