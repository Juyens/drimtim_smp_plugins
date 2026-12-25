package dev.drimtim.smphotplug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonSerializer;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.internal.bind.TreeTypeAdapter;
import com.google.gson.internal.bind.TypeAdapters;
import dev.drimtim.neighbour.Neighbour;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import javax.management.ObjectName;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class CleanupTest {

    public interface GreetListener {}

    /** What a plugin would leave around: loaded again by a loader of its own. */
    static final class Guest extends TimerTask
            implements GreetListener, Thread.UncaughtExceptionHandler, Executor, Callable<Object>, ThreadFactory, ChannelHandler, GenericFutureListener<Future<Object>> {

        /** Goes on waiting even when asked to stop, as some libraries do. */
        @Override
        public Object call() {
            while (true) {
                LockSupport.park(this);
                Thread.interrupted();
            }
        }

        @Override
        public void execute(Runnable task) {
            task.run();
        }

        @Override
        public void uncaughtException(Thread thread, Throwable error) {}

        @Override
        public void operationComplete(Future<Object> future) {}

        @Override
        public void handlerAdded(ChannelHandlerContext context) {}

        @Override
        public void handlerRemoved(ChannelHandlerContext context) {}

        @Override
        @SuppressWarnings("deprecation")
        public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {}

        @Override
        public Thread newThread(Runnable task) {
            return new Thread(task, "guest-pool");
        }

        @Override
        public void run() {
            while (true) {
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    // On purpose: this is what a badly written plugin does.
                }
            }
        }
    }

    static final class Host implements GreetListener {

        GreetListener greeter = this;
        GreetListener unknown;
        final Map<String, Object> map = new HashMap<>();
        GreetListener[] greetListeners = {this};
        final ThreadLocal<Object> local = new ThreadLocal<>();
        SoftReference<Object> cache;
    }

    private static final class GuestLoader extends ClassLoader {

        GuestLoader() {
            super(CleanupTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(Guest.class.getName())) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                return loaded;
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }

        Object guest() throws ReflectiveOperationException {
            var constructor = loadClass(Guest.class.getName()).getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        }
    }

    // The JVM cannot unlock a loaded library until it ends, so the folder stays.
    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path folder;

    @BeforeAll
    static void loadLibrary() throws IOException {
        Jvm.load(folder);
    }

    /** A list as some libraries write them, where the array is longer than what it holds. */
    static final class Counted {

        int size;
        GreetListener[] listeners;
    }

    private static void clean(Cleaner cleaner, List<Object> roots) {
        for (int i = 0; i < 5; i++) {
            List<Cleaner.Finding> findings = cleaner.find(roots);
            if (findings.isEmpty()) {
                return;
            }
            cleaner.apply(findings);
        }
    }

    @Test
    void doesNotKeepThePluginInItsOwnSnapshots() throws Exception {
        GuestLoader loader = new GuestLoader();
        Host host = new Host();
        host.greeter = Neighbour.wrap(loader.guest());
        Snapshot later = Snapshot.take(List.of(host), Host.class.getClassLoader(), false);
        host.greeter = host;
        Cleaner cleaner = new Cleaner(
                new Ownership(List.of(loader)),
                new Ownership(List.of()),
                Snapshot.take(List.of(host), Host.class.getClassLoader(), false),
                List.of(later),
                List.of());
        assertFalse(cleaner.find(List.of(host)).isEmpty());

        clean(cleaner, List.of(host));

        assertEquals(List.of(), cleaner.find(List.of(host)));
        assertEquals(host, host.greeter);
    }

    @Test
    void endsAPoolWhoseThreadsLookLikeAnyOther() throws Exception {
        Thread[] made = new Thread[1];
        var pool = Executors.newScheduledThreadPool(1, task -> made[0] = new Thread(task, "plain-pool"));
        pool.schedule(() -> {}, 1, TimeUnit.HOURS);
        PluginThreads threads = new PluginThreads(new Ownership(List.of(new GuestLoader())), List.of());

        List<Object> held = threads.sources(List.of(new ArrayList<>(List.of(pool))));
        assertEquals(List.of(pool), held);
        threads.end(List.of(held), List.of(made[0]), Duration.ZERO, false);

        made[0].join(2000);
        assertFalse(made[0].isAlive());
    }

    @Test
    void renewsIdleThreadsAndLeavesThePoolAsItWas() throws Exception {
        List<Thread> made = Collections.synchronizedList(new ArrayList<>());
        ThreadPoolExecutor pool = (ThreadPoolExecutor) Executors.newFixedThreadPool(1, task -> {
            made.add(new Thread(task, "server-pool"));
            return made.getLast();
        });
        pool.submit(() -> {}).get();

        PluginThreads.renewIdle();

        assertFalse(made.getFirst().isAlive());
        assertEquals("done", pool.submit(() -> "done").get());
        assertEquals(1, pool.getCorePoolSize());
        assertEquals(0, pool.getKeepAliveTime(TimeUnit.NANOSECONDS));
        assertTrue(made.getLast().isAlive());
        pool.shutdownNow();
    }

    @Test
    void leavesThePlacesThatBelongToAllOfJava() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        Thread.UncaughtExceptionHandler original = (thread, error) -> {};
        Thread.setDefaultUncaughtExceptionHandler(original);
        Host host = new Host();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        ObjectName name = new ObjectName("test:type=State");
        var management = ManagementFactory.getPlatformMBeanServer();

        Thread.setDefaultUncaughtExceptionHandler((Thread.UncaughtExceptionHandler) guest);
        management.registerMBean(new Neighbour.State(guest), name);
        try {
            clean(cleaner, List.of(host));

            assertEquals(original, Thread.getDefaultUncaughtExceptionHandler());
            assertFalse(management.isRegistered(name));
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(null);
        }
    }

    @Test
    void emptiesTheMethodsThatJavaRemembers() throws Exception {
        GuestLoader loader = new GuestLoader();
        SoftReference<Object> method = new SoftReference<>(loader.guest().getClass().getDeclaredMethods()[0]);

        Remains.emptyCaches(new Ownership(List.of(loader)));

        assertNull(method.get());
    }

    @Test
    void finishesWhatJavaWouldNeverClean() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        AtomicBoolean isDone = new AtomicBoolean();
        Runnable action = Neighbour.closer(guest, isDone);
        java.lang.ref.Cleaner waiting = java.lang.ref.Cleaner.create();
        Host host = new Host();
        host.map.put("cleaner", new Object[] {waiting});
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        waiting.register(host, action);

        clean(cleaner, List.of(host));

        assertTrue(isDone.get());
        assertEquals(List.of(), cleaner.find(List.of(host)));
    }

    @Test
    void removesTheConvertersThatThePluginAdded() throws Exception {
        GuestLoader loader = new GuestLoader();
        Class<?> guest = loader.guest().getClass();
        Host host = new Host();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        List<TypeAdapterFactory> converters = new ArrayList<>(List.of(TypeAdapters.STRING_FACTORY));
        JsonSerializer<Object> serializer = (value, type, context) -> null;
        converters.add(TreeTypeAdapter.newTypeHierarchyFactory(guest, serializer));
        host.map.put("converters", converters);

        clean(cleaner, List.of(host));

        assertEquals(List.of(TypeAdapters.STRING_FACTORY), converters);
    }

    @Test
    void removesWhatIsAttachedToAClassOfTheServer() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        ClassValue<Object> attached = Neighbour.attached(guest);
        ClassValue<Object> kept = Neighbour.attached("kept");
        attached.get(Neighbour.class);
        kept.get(Neighbour.class);
        Host host = new Host();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        assertFalse(cleaner.find(List.of(host)).isEmpty());

        clean(cleaner, List.of(host));

        assertEquals(List.of(), cleaner.find(List.of(host)));
        assertEquals("kept", kept.get(Neighbour.class));
    }

    @Test
    void removesWhatACacheKnowsAboutThePlugin() throws Exception {
        record TypeKey(Class<?> type) {}
        GuestLoader loader = new GuestLoader();
        Class<?> guest = loader.guest().getClass();
        Host host = new Host();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        Map<Object, Object> cache = new HashMap<>(Map.of(new TypeKey(guest), new Object[] {guest}, "kept", "kept"));
        host.map.put("cache", cache);

        clean(cleaner, List.of(host));

        assertEquals(Map.of("kept", "kept"), cache);
    }

    @Test
    void stopsThreadsWhoseLocksHideTheError() throws Exception {
        GuestLoader loader = new GuestLoader();
        Executor guest = (Executor) loader.guest();
        Thread thread = new Thread(() -> guest.execute(Neighbour.stubbornQueue(guest)), "stubborn-queue");
        thread.setDaemon(true);
        thread.start();
        Thread.sleep(50);

        new PluginThreads(new Ownership(List.of(loader)), List.of()).end(List.of(), List.of(), Duration.ZERO, true);

        thread.join(5_000);
        assertFalse(thread.isAlive());
    }

    @Test
    void endsVirtualThreadsAndTheirPools() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        var pool = Executors.newScheduledThreadPool(1, Thread.ofVirtual().factory());
        pool.scheduleAtFixedRate((Runnable) () -> ((Executor) guest).execute(() -> {}), 0, 10, TimeUnit.MILLISECONDS);
        Thread alone = Thread.ofVirtual().start(() -> ((Executor) guest).execute(Neighbour.waiter()));
        while (alone.getState() != Thread.State.TIMED_WAITING) {
            Thread.sleep(5);
        }

        PluginThreads.Outcome outcome = new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(new ArrayList<>(List.of(pool))), List.of(), Duration.ZERO, false);

        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertTrue(alone.join(Duration.ofSeconds(5)));
        assertEquals(Set.of(), outcome.alive());
    }

    @Test
    void endsWorkThatNobodyHoldsAnyMore() throws Exception {
        GuestLoader loader = new GuestLoader();
        Runnable guest = (Runnable) loader.guest();
        Executors.newScheduledThreadPool(1, Thread.ofVirtual().factory()).schedule(guest, 1, TimeUnit.HOURS);
        CompletableFuture.delayedExecutor(1, TimeUnit.HOURS, (Executor) guest).execute(() -> {});
        CompletableFuture.runAsync(guest, CompletableFuture.delayedExecutor(1, TimeUnit.HOURS));
        guest = null;

        new PluginThreads(new Ownership(List.of(loader)), List.of()).endHidden(List.of());

        WeakReference<Object> left = new WeakReference<>(loader);
        loader = null;
        for (int i = 0; i < 20 && left.get() != null; i++) {
            Thread.sleep(50);
            Jvm.collectGarbage();
        }
        assertNull(left.get());
    }

    @Test
    void takesOnlyThePluginsWorkOutOfASharedPool() throws Exception {
        GuestLoader loader = new GuestLoader();
        var pool = Executors.newScheduledThreadPool(1);
        pool.schedule(() -> {}, 1, TimeUnit.HOURS);
        pool.schedule((Runnable) loader.guest(), 1, TimeUnit.HOURS);

        new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(), List.of(new Object[] {pool}), Duration.ZERO, false);

        assertFalse(pool.isShutdown());
        assertEquals(1, ((ThreadPoolExecutor) pool).getQueue().size());
        pool.shutdownNow();
    }

    @Test
    void doesNotCloseAPoolThatTheServerUses() throws Exception {
        GuestLoader loader = new GuestLoader();
        var pool = Executors.newFixedThreadPool(2);
        pool.submit(Neighbour.sleeper(loader.guest()));
        Thread.sleep(50);

        new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(), List.of(new Object[] {pool}), Duration.ZERO, true);

        assertFalse(pool.isShutdown());
        assertEquals("done", pool.submit(() -> "done").get());
        pool.shutdownNow();
    }

    @Test
    void closesTheFilesThatThePluginLeftOpen(@TempDir Path folder) throws Exception {
        FileChannel file = FileChannel.open(
                folder.resolve("data"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        PluginThreads threads = new PluginThreads(new Ownership(List.of(new GuestLoader())), List.of());

        threads.end(List.of(new ArrayList<>(List.of(file))), List.of(), Duration.ZERO, false);

        assertEquals(1, threads.closeResources().size());
        assertFalse(file.isOpen());
    }

    @Test
    void remembersOnlyWhatAPluginReplaced() throws Exception {
        GuestLoader loader = new GuestLoader();
        Host host = new Host();
        Host original = new Host();
        host.greeter = original;
        host.unknown = original;
        Snapshot snapshot = Snapshot.take(List.of(host), Host.class.getClassLoader(), false);
        List<Object> fields = Arrays.asList(new Memory().values(host));
        host.greeter = (GreetListener) loader.guest();
        host.unknown = host;

        snapshot.refresh();

        assertEquals(original, snapshot.before(host, fields.indexOf(original)));
        assertEquals(host, snapshot.before(host, fields.lastIndexOf(original)));
    }

    @Test
    void leavesAChangedThingAsItsSiblings() throws Exception {
        GuestLoader loader = new GuestLoader();
        Host host = new Host();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        Object target = new Object();
        Neighbour.Slot changed = Neighbour.slot(target);
        host.map.put("a", Neighbour.slot(target));
        host.map.put("b", changed);
        host.map.put("c", Neighbour.slot(target));
        changed.whenChanged = (Runnable) loader.guest();

        clean(cleaner, List.of(host));

        assertEquals(3, host.map.size());
        assertEquals(Neighbour.slot(target).whenChanged.getClass(), changed.whenChanged.getClass());
    }

    @Test
    void removesWhatWrapsThePlugin() throws Exception {
        Host host = new Host();
        GuestLoader loader = new GuestLoader();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        Object guest = loader.guest();
        host.greetListeners = new GreetListener[] {host, Neighbour.wrap(guest)};
        List<Runnable> pending = new ArrayList<>(List.of(Neighbour.task("other"), Neighbour.task(guest)));

        clean(cleaner, List.of(host, pending));

        assertEquals(List.of(host), List.of(host.greetListeners));
        assertEquals(1, pending.size());
    }

    @Test
    void leavesTheNetworkWorking() throws Exception {
        Host host = new Host();
        GuestLoader loader = new GuestLoader();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        EmbeddedChannel channel = new EmbeddedChannel();
        AtomicBoolean isTold = new AtomicBoolean();
        channel.pipeline().addLast("guest", (ChannelHandler) loader.guest());
        channel.pipeline().addLast("mine", new ChannelInboundHandlerAdapter());
        channel.closeFuture().addListener(listener(loader.guest()));
        channel.closeFuture().addListener(future -> isTold.set(true));

        clean(cleaner, List.of(channel));

        assertEquals(List.of(), cleaner.find(List.of(channel)));
        assertNull(channel.pipeline().get("guest"));
        assertNotNull(channel.pipeline().get("mine"));
        channel.close();
        assertTrue(isTold.get());
    }

    @SuppressWarnings("unchecked")
    private static GenericFutureListener<Future<Void>> listener(Object guest) {
        return (GenericFutureListener<Future<Void>>) guest;
    }

    @Test
    void reportsWhatItCouldBreak() throws Exception {
        GuestLoader loader = new GuestLoader();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), new Host());
        Counted counted = new Counted();
        counted.listeners = new GreetListener[] {(GreetListener) loader.guest()};
        counted.size = 1;

        Cleaner.Result result = cleaner.apply(cleaner.find(List.of(counted)));

        assertEquals(0, result.fixed());
        assertEquals(1, counted.listeners.length);
        assertEquals(1, result.left().size());
    }

    private static Cleaner cleaner(Ownership owner, Host host) {
        Snapshot snapshot = Snapshot.take(List.of(host), Host.class.getClassLoader(), false);
        return new Cleaner(owner, new Ownership(List.of()), snapshot, List.of(), List.of());
    }

    @Test
    void undoesEveryReferenceItUnderstands() throws Exception {
        Host host = new Host();
        GuestLoader loader = new GuestLoader();
        Cleaner cleaner = cleaner(new Ownership(List.of(loader)), host);
        host.greeter = (GreetListener) loader.guest();
        host.map.put("mine", "stays");
        host.map.put("guest", loader.guest());
        host.greetListeners = new GreetListener[] {host, (GreetListener) loader.guest()};
        host.local.set(loader.guest());
        host.cache = new SoftReference<>(loader.guest());

        List<Object> roots = List.of(host, Thread.currentThread());
        for (int i = 0; i < 5; i++) {
            List<Cleaner.Finding> findings = cleaner.find(roots);
            if (findings.isEmpty()) {
                break;
            }
            cleaner.apply(findings);
        }

        assertEquals(List.of(), cleaner.find(roots));
        assertEquals(host, host.greeter);
        assertEquals(Map.of("mine", "stays"), host.map);
        assertEquals(List.of(host), List.of(host.greetListeners));
        assertNull(host.local.get());
        assertNull(host.cache.get());

        WeakReference<ClassLoader> memory = new WeakReference<>(loader);
        loader = null;
        cleaner = null;
        for (int i = 0; i < 10 && memory.get() != null; i++) {
            Jvm.collectGarbage();
            Thread.sleep(20);
        }
        assertNull(memory.get());
    }

    @Test
    void reportsWhatItDoesNotUnderstandInsteadOfBreakingIt() throws Exception {
        Host host = new Host();
        GuestLoader loader = new GuestLoader();
        // As at startup: nothing is known about a field that was empty.
        Snapshot snapshot = Snapshot.take(List.of(host), Host.class.getClassLoader(), true);
        Cleaner cleaner = new Cleaner(new Ownership(List.of(loader)), new Ownership(List.of()), snapshot, List.of(), List.of());
        host.unknown = (GreetListener) loader.guest();

        Cleaner.Result result = cleaner.apply(cleaner.find(List.of(host)));

        assertEquals(Set.of(Host.class.getName() + ".unknown"), result.left());
        assertNotNull(host.unknown);
    }

    @Test
    void stopsThreadsThatIgnoreInterruptsAndSaysSo() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        Thread thread = new Thread((Runnable) guest, "stubborn");
        thread.setDaemon(true);
        thread.start();
        Thread.sleep(50);

        PluginThreads threads = new PluginThreads(new Ownership(List.of(loader)), List.of());
        PluginThreads.Outcome spared = threads.end(List.of(guest), List.of(), Duration.ZERO, false);
        assertEquals(Set.of("stubborn"), spared.alive());

        PluginThreads.Outcome outcome = threads.end(List.of(guest), List.of(), Duration.ZERO, true);
        assertEquals(Set.of("stubborn"), outcome.forced());
        assertEquals(Set.of(), outcome.alive());
        assertFalse(thread.isAlive());
    }

    @Test
    void doesNotWarnAboutThreadsThatOnlySlept() throws Exception {
        GuestLoader loader = new GuestLoader();
        Runnable task = Neighbour.sleeper(loader.guest());
        Thread asleep = new Thread(task, "guest-asleep");
        asleep.start();
        while (asleep.getState() != Thread.State.WAITING) {
            Thread.sleep(5);
        }

        PluginThreads.Outcome outcome = new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(), List.of(), Duration.ofMillis(500), true);

        asleep.join(5_000);
        assertFalse(asleep.isAlive());
        assertEquals(Set.of(), outcome.forced());
    }

    @Test
    void endsPoolsThatOnlyTheirIdleThreadsKnow() throws Exception {
        GuestLoader loader = new GuestLoader();
        Object guest = loader.guest();
        var pool = Executors.newFixedThreadPool(1, (ThreadFactory) guest);
        pool.submit(() -> { }).get();

        PluginThreads threads = new PluginThreads(new Ownership(List.of(loader)), List.of());
        PluginThreads.Outcome outcome = threads.end(List.of(), List.of(), Duration.ofSeconds(1), false);

        assertEquals(new PluginThreads.Outcome(1, Set.of(), Set.of()), outcome);
        assertTrue(pool.isTerminated());
    }

    @Test
    void endsWebClientsThatOnlyTheirThreadKnows() throws Exception {
        GuestLoader loader = new GuestLoader();
        HttpClient client = HttpClient.newBuilder()
                .executor(Executors.newSingleThreadExecutor((ThreadFactory) loader.guest()))
                .build();

        new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(), List.of(), Duration.ofSeconds(1), false);

        assertTrue(client.isTerminated());
    }

    @Test
    void endsTimersThatOnlyTheirThreadKnows() throws Exception {
        GuestLoader loader = new GuestLoader();
        Timer ofGuest = new Timer("guest-timer");
        ofGuest.schedule((TimerTask) loader.guest(), Duration.ofHours(1).toMillis());
        Timer ofServer = new Timer("server-timer");
        ofServer.schedule(new Guest(), Duration.ofHours(1).toMillis());

        new PluginThreads(new Ownership(List.of(loader)), List.of())
                .end(List.of(), List.of(), Duration.ofSeconds(1), false);

        Set<String> alive = new HashSet<>();
        for (int i = 0; i < 100 && (alive.isEmpty() || alive.contains("guest-timer")); i++) {
            Thread.sleep(20);
            alive.clear();
            Thread.getAllStackTraces().keySet().forEach(thread -> alive.add(thread.getName()));
        }
        assertFalse(alive.contains("guest-timer"));
        assertTrue(alive.contains("server-timer"));
        ofServer.cancel();
    }

    static final MethodHandle SHARED = MethodHandles.identity(Object.class);

    @Test
    void emptiesTheCachesOfTheJvm() throws Exception {
        GuestLoader loader = new GuestLoader();
        Class<?> type = loader.guest().getClass();
        SHARED.asType(MethodType.methodType(type, type));
        SoftReference<Object> own = new SoftReference<>(loader.guest());
        SoftReference<Object> other = new SoftReference<>(new Object());

        assertTrue(Remains.emptyCaches(new Ownership(List.of(loader))) >= 2);

        assertNull(own.get());
        assertNotNull(other.get());
    }

    @Test
    void knowsWhenAThreadIsWriting() {
        var write = new StackTraceElement("java.io.FileOutputStream", "writeBytes", null, -2);
        var query = new StackTraceElement("org.sqlite.jdbc3.JDBC3Statement", "executeUpdate", null, 1);
        var sleep = new StackTraceElement("java.lang.Thread", "sleep", null, 1);
        assertTrue(PluginThreads.isWriting(new StackTraceElement[] {write, sleep}));
        assertTrue(PluginThreads.isWriting(new StackTraceElement[] {sleep, query}));
        assertFalse(PluginThreads.isWriting(new StackTraceElement[] {sleep}));
    }

    @Test
    void picksTheLibraryOfTheMachine() {
        assertEquals("windows-x86_64/hotplug.dll", Jvm.libraryName("Windows 11", "amd64"));
        assertEquals("linux-aarch64/libhotplug.so", Jvm.libraryName("Linux", "aarch64"));
    }

    @Test
    void copiesTheDataOfThePluginsCollections() {
        assertEquals(new ArrayList<>(List.of(1, 2)), Cleaner.plainCopy(List.of(1, 2)));
        assertEquals(Map.of("a", 1), Cleaner.plainCopy(Map.of("a", 1)));
        assertNull(Cleaner.plainCopy("text"));
    }
}
