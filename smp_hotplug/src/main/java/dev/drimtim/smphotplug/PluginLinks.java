package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Tells when looking into a class would tie its plugin to another one.
 *
 * <p>A plugin may mention others that it never used so far. Listing its fields makes the JVM
 * load their types, and from then on neither plugin leaves without the other.
 */
final class PluginLinks {

    private final Map<ClassLoader, Set<String>> known = new HashMap<>();
    private final Map<String, Boolean> foreign = new HashMap<>();

    boolean wouldLink(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        if (!(loader instanceof ConfiguredPluginClassLoader)) {
            return false;
        }
        for (String signature : Jvm.fieldTypes(type)) {
            int start = signature == null ? -1 : signature.indexOf('L');
            if (start < 0) {
                continue;
            }
            String name = signature.substring(start + 1, signature.length() - 1);
            if (!known(loader).contains(name.replace('/', '.')) && isOfAnotherPlugin(name, loader)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> known(ClassLoader loader) {
        return known.computeIfAbsent(loader, key -> {
            Set<String> names = new HashSet<>();
            for (Class<?> type : Jvm.usedClasses(loader)) {
                names.add(type.getName());
            }
            return names;
        });
    }

    private boolean isOfAnotherPlugin(String name, ClassLoader loader) {
        String file = name + ".class";
        return foreign.computeIfAbsent(name, key -> isInAnyPlugin(file)) && loader.getResource(file) == null;
    }

    private static boolean isInAnyPlugin(String file) {
        if (Bukkit.getServer() == null) {
            return false;
        }
        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            if (plugin.getClass().getClassLoader().getResource(file) != null) {
                return true;
            }
        }
        return false;
    }
}
