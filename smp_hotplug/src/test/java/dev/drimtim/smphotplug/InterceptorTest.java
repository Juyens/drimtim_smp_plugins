package dev.drimtim.smphotplug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.drimtim.smphotplug.bridge.PluginWork;
import java.io.InputStream;
import java.util.List;
import java.util.Timer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class InterceptorTest {

    /** What a plugin does, loaded again with its code changed. */
    public static final class Work implements Function<AtomicInteger, List<Object>> {

        @Override
        public List<Object> apply(AtomicInteger count) {
            Thread thread = new Thread(count::incrementAndGet);
            thread.start();
            ExecutorService made = Executors.newFixedThreadPool(1);
            ThreadPoolExecutor nested = new ThreadPoolExecutor(
                    1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), new ThreadPoolExecutor.AbortPolicy());
            Timer timer = new Timer("work", true);
            CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS).execute(count::incrementAndGet);
            CompletableFuture.runAsync(count::incrementAndGet, CompletableFuture.delayedExecutor(1, TimeUnit.HOURS));
            return List.of(thread, made, nested, timer);
        }
    }

    private static byte[] code(Class<?> type) throws Exception {
        try (InputStream in = type.getResourceAsStream(type.getName().substring(type.getPackageName().length() + 1) + ".class")) {
            return in.readAllBytes();
        }
    }

    @Test
    void notesWhatAPluginStartsWithoutChangingWhatItDoes() throws Exception {
        byte[] changed = Interceptor.change(code(Work.class), "Guest");
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                return name.equals(Work.class.getName())
                        ? defineClass(name, changed, 0, changed.length)
                        : super.loadClass(name, resolve);
            }
        };
        @SuppressWarnings("unchecked")
        var work = (Function<AtomicInteger, List<Object>>) loader.loadClass(Work.class.getName()).getConstructor().newInstance();
        AtomicInteger count = new AtomicInteger();

        List<Object> things = work.apply(count);

        for (Object thing : things) {
            assertTrue(PluginWork.of("Guest").stream().anyMatch(noted -> noted == thing), thing::toString);
        }
        for (int i = 0; i < 200 && count.get() < 2; i++) {
            Thread.sleep(10);
        }
        assertEquals(2, count.get());
        // The one for an hour later is the only one still waiting.
        assertEquals(1, PluginWork.forget("Guest"));
        assertEquals(List.of(), PluginWork.of("Guest"));
        things.forEach(thing -> {
            if (thing instanceof ExecutorService pool) {
                pool.shutdownNow();
            }
        });
    }

    @Test
    void leavesTheRestAsItIs() throws Exception {
        byte[] code = code(Report.class);

        assertSame(code, Interceptor.change(code, "Guest"));
    }

    @Test
    void endsAThreadThatLooksLikeAnyOther() throws Exception {
        Thread plain = new Thread(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                // Asked to end.
            }
        });
        plain.start();

        new PluginThreads(new Ownership(List.of()), List.of(), List.of(plain))
                .end(List.of(), List.of(), java.time.Duration.ZERO, false);

        plain.join(5_000);
        assertFalse(plain.isAlive());
    }
}
