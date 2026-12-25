package dev.drimtim.smphotplug;

import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import java.lang.ref.Reference;
import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Follows references through the server's structures, leaving the worlds out.
 *
 * <p>It only reads raw references, never calls methods of what it finds, so it runs outside
 * the main thread while the server keeps ticking.
 */
final class Walker {

    private static final int MAX_OBJECTS = 20_000_000;
    // What remembering an object takes, with room to grow.
    private static final int BYTES_PER_OBJECT = 48;
    private static final int MAX_ARRAY = 5_000_000;

    private final Memory memory;
    private final boolean worlds;
    private final Map<Class<?>, Boolean> skipped = new IdentityHashMap<>();
    private boolean isComplete = true;

    Walker(Memory memory) {
        this(memory, false);
    }

    /** With the worlds it takes long, so that is only for looking and not for fixing. */
    Walker(Memory memory, boolean worlds) {
        this.memory = memory;
        this.worlds = worlds;
    }

    /** Whether there was enough memory to look at everything. */
    boolean isComplete() {
        return isComplete;
    }

    interface Visitor {
        /** Called for every reference; returns whether to go on through it. */
        boolean visit(Object holder, int index, Object value);
    }

    /** Visits everything reachable and returns where each object was first found. */
    Map<Object, Object> walk(Collection<?> roots, int depth, int limit, Visitor visitor) {
        Map<Object, Object> parents = new IdentityHashMap<>();
        walk(roots, depth, limit, visitor, parents);
        return parents;
    }

    /** Goes on from other roots, only through what was not reached before. */
    void walk(Collection<?> roots, int depth, int limit, Visitor visitor, Map<Object, Object> parents) {
        Deque<Object> pending = new ArrayDeque<>();
        for (Object root : roots) {
            if (root != null && parents.putIfAbsent(root, root) == null) {
                pending.add(root);
            }
        }
        Runtime runtime = Runtime.getRuntime();
        long free = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
        long max = Math.min(Math.min(limit, MAX_OBJECTS), free / BYTES_PER_OBJECT);
        Deque<Object> next = new ArrayDeque<>();
        for (int level = 0; level < depth && !pending.isEmpty(); level++) {
            while (!pending.isEmpty()) {
                Object holder = pending.poll();
                Object[] values = memory.values(holder);
                for (int i = 0; i < values.length; i++) {
                    Object value = values[i];
                    if (value == null || isWeak(holder, i) || !visitor.visit(holder, i, value)) {
                        continue;
                    }
                    if (skips(value)) {
                        continue;
                    }
                    if (parents.size() >= max) {
                        isComplete = false;
                    } else if (parents.putIfAbsent(value, holder) == null) {
                        // A long linked list is not a deep structure.
                        (isNode(value) ? pending : next).add(value);
                    }
                }
            }
            Deque<Object> empty = pending;
            pending = next;
            next = empty;
        }
    }

    /** The links that collections are made of. */
    static boolean isNode(Object object) {
        String name = object.getClass().getName();
        return name.startsWith("java.util.") && (name.contains("$Node") || name.contains("Entry"));
    }

    /** Weak references do not keep anything in memory. Soft ones do, sometimes for hours. */
    boolean isWeak(Object holder, int index) {
        return holder instanceof Reference<?>
                && !(holder instanceof SoftReference<?>)
                && memory.name(holder, index).equals("referent");
    }

    private boolean skips(Object value) {
        // The loader of a plugin remembers who loaded it, which may be another plugin.
        if (value instanceof Class<?>
                || value instanceof ClassLoader && !(value instanceof ConfiguredPluginClassLoader)) {
            return true;
        }
        // The running ones are roots already; the others wait somewhere, such as for the shutdown.
        if (value instanceof Thread thread) {
            return thread.isAlive();
        }
        if (value instanceof Object[] array && array.length > MAX_ARRAY) {
            return true;
        }
        return skipped.computeIfAbsent(value.getClass(), type -> skipsType(type) || memory.isLeaf(type));
    }

    private boolean skipsType(Class<?> type) {
        String name = type.getName();
        return name.startsWith("java.lang.invoke.")
                || (!worlds && isWorld(name))
                || name.startsWith("dev.drimtim.smphotplug.") && !name.endsWith("$Watched");
    }

    private static boolean isWorld(String type) {
        return type.startsWith("net.minecraft.server.level.ServerLevel")
                || type.startsWith("net.minecraft.world.level.chunk")
                || type.startsWith("ca.spottedleaf.moonrise");
    }

    /** Code the JVM generates on its own; it goes away by itself with whoever uses it. */
    static boolean isJvmCache(Class<?> type) {
        return type.isHidden() || type.getName().startsWith("java.lang.invoke.");
    }

    /** Classes with static fields worth looking at. */
    static List<Object> staticRoots(Class<?>[] classes, Predicate<Class<?>> filter) {
        List<Object> roots = new ArrayList<>();
        for (Class<?> type : classes) {
            if (!type.isArray() && !type.isPrimitive() && !isJvmCache(type) && filter.test(type)) {
                roots.add(type);
            }
        }
        return roots;
    }
}
