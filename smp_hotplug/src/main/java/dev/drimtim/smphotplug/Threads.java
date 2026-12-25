package dev.drimtim.smphotplug;

import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.stream.Stream;

/** Finds the threads that are running, of both kinds that Java has. */
final class Threads {

    private static final String CONTAINERS = "jdk.internal.vm.ThreadContainers";
    private static final String CONTAINER = "jdk.internal.vm.ThreadContainer";

    private Threads() {}

    /** Java leaves the virtual ones out of its own list. */
    static Set<Thread> all() {
        Set<Thread> threads = Collections.newSetFromMap(new IdentityHashMap<>());
        threads.addAll(Thread.getAllStackTraces().keySet());
        try {
            Class<?> container = Class.forName(CONTAINER);
            Object root = Memory.lookup()
                    .findStatic(Class.forName(CONTAINERS), "root", MethodType.methodType(container))
                    .invoke();
            add(root, container, threads);
        } catch (Throwable e) {
            throw new IllegalStateException("This Java keeps its threads elsewhere", e);
        }
        threads.removeIf(thread -> !thread.isAlive());
        return threads;
    }

    private static void add(Object holder, Class<?> container, Set<Thread> threads) throws Throwable {
        MethodType stream = MethodType.methodType(Stream.class);
        Stream<?> own = (Stream<?>) Memory.lookup().findVirtual(container, "threads", stream).invoke(holder);
        own.forEach(thread -> threads.add((Thread) thread));
        Stream<?> children = (Stream<?>) Memory.lookup().findVirtual(container, "children", stream).invoke(holder);
        for (Object child : children.toList()) {
            add(child, container, threads);
        }
    }
}
