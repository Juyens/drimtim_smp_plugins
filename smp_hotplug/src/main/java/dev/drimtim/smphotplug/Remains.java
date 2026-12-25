package dev.drimtim.smphotplug;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.ref.SoftReference;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.plugin.java.PluginClassLoader;

/** Looks into removed plugins that are still in memory. */
final class Remains {

    private Remains() {}

    /**
     * Empties the caches that hold the plugins. The JVM does the same on its own, but only
     * when memory is about to run out.
     */
    static int emptyCaches(Ownership owner) {
        int emptied = 0;
        for (Object found : Jvm.instances(SoftReference.class::isAssignableFrom)) {
            SoftReference<?> reference = (SoftReference<?>) found;
            if (mentions(owner, reference.get())) {
                reference.clear();
                emptied++;
            }
        }
        return emptied;
    }

    private static boolean mentions(Ownership owner, Object value) {
        return switch (value) {
            // The JVM keeps the last form of its own handles, with the classes that used them.
            case MethodHandle handle -> owner.owns(handle) || mentions(owner, handle.type());
            case MethodType type ->
                owner.owns(type.returnType()) || type.parameterList().stream().anyMatch(owner::owns);
            case null, default -> owner.owns(value);
        };
    }

    /** What still uses the plugins, as far as it can be seen. */
    static Set<String> holders(Ownership owner, Cleaner cleaner, List<Object> roots) {
        List<Cleaner.Finding> findings = cleaner.find(roots, true);
        findings.forEach(cleaner::noteKeeper);
        Set<String> holders = new TreeSet<>(cleaner.describe(findings));
        Set<ClassLoader> loaders = new HashSet<>();
        for (Class<?> type : Jvm.loadedClasses()) {
            loaders.add(type.getClassLoader());
        }
        loaders.removeIf(loader -> loader == null || owner.owns(loader));
        for (ClassLoader loader : loaders) {
            for (Class<?> type : Jvm.usedClasses(loader)) {
                if (owner.owns(type)) {
                    holders.add("the code of " + name(loader) + ", through " + type.getName());
                    if (loader instanceof PluginClassLoader plugin && plugin.getPlugin() != null) {
                        cleaner.keepers().add(plugin.getPlugin().getName());
                    }
                    break;
                }
            }
        }
        return holders;
    }

    private static String name(ClassLoader loader) {
        return loader instanceof PluginClassLoader plugin && plugin.getPlugin() != null
                ? plugin.getPlugin().getName()
                : loader.toString();
    }
}
