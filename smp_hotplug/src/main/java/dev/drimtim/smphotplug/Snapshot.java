package dev.drimtim.smphotplug;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;

/** What the server's fields pointed to at some moment, to put back what a plugin replaces. */
final class Snapshot {

    private static final int DEPTH = 9;
    private static final int LIMIT = 200_000;

    /** Remembering an object must not be what keeps it in memory. */
    private static final class Key extends WeakReference<Object> {

        private final int hash;

        Key(Object object) {
            super(object);
            hash = System.identityHashCode(object);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || (other instanceof Key key && get() != null && get() == key.get());
        }
    }

    private final Map<Key, Object[]> values = new HashMap<>();
    private final boolean isStartup;

    private Snapshot(boolean isStartup) {
        this.isStartup = isStartup;
    }

    /** With isStartup, an empty field means nothing: the server had not filled it yet. */
    static Snapshot take(Collection<?> roots, ClassLoader server, boolean isStartup) {
        Memory memory = new Memory();
        Snapshot snapshot = new Snapshot(isStartup);
        List<Object> all = Walker.staticRoots(Jvm.loadedClasses(), type -> type.getClassLoader() == server);
        all.addAll(roots);
        for (Object holder : new Walker(memory).walk(all, DEPTH, LIMIT, (h, i, v) -> true).keySet()) {
            // What collections hold changes all the time; only the fields themselves matter.
            if (holder instanceof Object[] || isCollection(holder.getClass().getName())) {
                continue;
            }
            Object[] held = memory.values(holder);
            if (held.length > 0) {
                snapshot.values.put(new Key(holder), held);
            }
        }
        // Java itself has a few places that belong to everyone, such as who hears of errors.
        for (Class<?> type : Jvm.loadedClasses()) {
            if (type.getClassLoader() == null && !type.isHidden() && !type.isArray()) {
                Object[] held = memory.values(type);
                if (held.length > 0) {
                    snapshot.values.put(new Key(type), held);
                }
            }
        }
        return snapshot;
    }

    private static boolean isCollection(String type) {
        return type.startsWith("java.util.") && !type.startsWith("java.util.logging.");
    }

    int size() {
        return values.size();
    }

    /** Whether what it says about that field can be trusted. */
    boolean knows(Object holder, int index) {
        Object[] held = values.get(new Key(holder));
        return held != null && index < held.length && (held[index] != null || !isStartup);
    }

    /**
     * Forgets the objects that are not in use any more. What it remembers of them would keep them
     * in memory, one through the other.
     */
    void keepOnly(Map<Object, Object> used) {
        values.keySet().removeIf(key -> key.get() == null || !used.containsKey(key.get()));
    }

    /** The old values, which may lead to a plugin by themselves. */
    Collection<Object[]> values() {
        return values.values();
    }

    /** What the holder had there; null when it was empty. */
    Object before(Object holder, int index) {
        return knows(holder, index) ? values.get(new Key(holder))[index] : null;
    }

    /**
     * Takes over what the server changed by itself since. Only where a plugin put something of
     * its own does the old value matter; any other would just keep things that nobody uses.
     */
    void refresh() {
        Memory memory = new Memory();
        values.forEach((key, held) -> {
            Object holder = key.get();
            if (holder == null) {
                return;
            }
            Object[] now = memory.values(holder);
            for (int i = 0; i < held.length && i < now.length; i++) {
                if (now[i] == null || isOfServer(now[i])) {
                    held[i] = now[i];
                }
            }
        });
    }

    private static boolean isOfServer(Object value) {
        ClassLoader loader = value.getClass().getClassLoader();
        return loader == null
                || loader == ClassLoader.getPlatformClassLoader()
                || loader == Bukkit.class.getClassLoader();
    }

    /** Forgets everything of a plugin, so that the snapshot itself does not keep it. */
    void forget(Ownership owner) {
        values.keySet().removeIf(key -> key.get() == null || owner.owns(key.get()));
        for (Object[] held : values.values()) {
            for (int i = 0; i < held.length; i++) {
                if (owner.owns(held[i])) {
                    held[i] = null;
                }
            }
        }
    }
}
