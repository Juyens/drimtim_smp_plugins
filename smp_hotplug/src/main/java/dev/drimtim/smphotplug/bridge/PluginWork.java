package dev.drimtim.smphotplug.bridge;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Where plugins pass through to start work, so that it is known whose it is.
 *
 * <p>It lives with the classes of the server, for all plugins to see it, and uses nothing but
 * Java itself.
 */
public final class PluginWork {

    /** Something a plugin made. It does not keep it in memory. */
    private static final class Made extends WeakReference<Object> {

        private final String plugin;

        private Made(Object thing, String plugin) {
            super(thing, GONE);
            this.plugin = plugin;
        }
    }

    /** Work for later, which can be emptied while it waits. */
    public static final class Later implements Runnable {

        private volatile Runnable work;

        private Later(Runnable work) {
            this.work = work;
        }

        @Override
        public void run() {
            Runnable now = work;
            work = null;
            if (now != null) {
                now.run();
            }
        }
    }

    private static final ReferenceQueue<Object> GONE = new ReferenceQueue<>();
    private static final Map<String, Set<Made>> MADE = new ConcurrentHashMap<>();

    private PluginWork() {}

    public static void made(Object thing, String plugin) {
        for (Object gone = GONE.poll(); gone != null; gone = GONE.poll()) {
            Set<Made> made = MADE.get(((Made) gone).plugin);
            if (made != null) {
                made.remove(gone);
            }
        }
        if (thing != null) {
            MADE.computeIfAbsent(plugin, name -> ConcurrentHashMap.newKeySet()).add(new Made(thing, plugin));
        }
    }

    public static void start(Thread thread, String plugin) {
        made(thread, plugin);
        thread.start();
    }

    public static Executor delayedExecutor(long delay, TimeUnit unit, String plugin) {
        return later(CompletableFuture.delayedExecutor(delay, unit), plugin);
    }

    public static Executor delayedExecutor(long delay, TimeUnit unit, Executor executor, String plugin) {
        return later(CompletableFuture.delayedExecutor(delay, unit, executor), plugin);
    }

    private static Executor later(Executor executor, String plugin) {
        return work -> {
            Later later = new Later(work);
            made(later, plugin);
            executor.execute(later);
        };
    }

    /** What the plugin made that still exists. */
    public static List<Object> of(String plugin) {
        List<Object> things = new ArrayList<>();
        for (Made made : MADE.getOrDefault(plugin, Set.of())) {
            Object thing = made.get();
            if (thing != null) {
                things.add(thing);
            }
        }
        return things;
    }

    /** Empties the work that was waiting and stops remembering the plugin. Returns how much waited. */
    public static int forget(String plugin) {
        int emptied = 0;
        for (Object thing : of(plugin)) {
            if (thing instanceof Later later && later.work != null) {
                later.work = null;
                emptied++;
            }
        }
        MADE.remove(plugin);
        return emptied;
    }
}
