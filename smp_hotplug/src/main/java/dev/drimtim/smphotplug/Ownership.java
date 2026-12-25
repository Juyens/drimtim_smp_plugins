package dev.drimtim.smphotplug;

import java.lang.reflect.Member;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Tells which objects belong to some plugins: those whose class came from their jars or libraries. */
final class Ownership {

    // A plugin can load its real code through its own loaders, whose parent is the plugin's.
    private static final int MAX_NESTING = 8;

    private final Set<ClassLoader> loaders = Collections.newSetFromMap(new IdentityHashMap<>());

    Ownership(Collection<? extends ClassLoader> loaders) {
        this.loaders.addAll(loaders);
    }

    boolean owns(Object object) {
        return switch (object) {
            case null -> false;
            case Class<?> type -> ownsLoader(type.getClassLoader(), 0);
            case ClassLoader loader -> ownsLoader(loader, 0);
            // Java hides what these hold, even from reflection.
            case Member member -> ownsLoader(member.getDeclaringClass().getClassLoader(), 0);
            default -> ownsLoader(object.getClass().getClassLoader(), 0);
        };
    }

    private boolean ownsLoader(ClassLoader loader, int nesting) {
        if (loader == null || nesting == MAX_NESTING) {
            return false;
        }
        // Some plugins isolate their libraries in a loader of their own kind without a parent.
        return loaders.contains(loader)
                || ownsLoader(loader.getParent(), nesting + 1)
                || ownsLoader(loader.getClass().getClassLoader(), nesting + 1);
    }
}
