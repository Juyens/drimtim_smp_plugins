package dev.drimtim.smphotplug;

import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.net.Socket;
import java.net.http.HttpClient;
import java.nio.channels.Channel;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.AbstractQueuedSynchronizer;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.sql.DataSource;

/**
 * Ends the background work of a plugin, from polite to forceful.
 *
 * <p>First nothing new is accepted and what already started gets time to finish. Then the
 * threads are asked to stop. Only what ignores that is ended by force, and between two rounds
 * of its work whenever it makes a pause.
 */
final class PluginThreads {

    /** What happened with the plugin's threads. */
    record Outcome(int finished, Set<String> forced, Set<String> alive) {}

    /** Something that was told to take no more work. */
    private record Closing(Object source, BooleanSupplier isDone, Runnable now) {}

    /** How much a thread has done. The time alone moves in steps too big to notice a short round. */
    private record Activity(long cpuTime, long waits) {

        static Activity of(Thread thread) {
            ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            ThreadInfo info = threads.getThreadInfo(thread.threadId());
            long waits = info == null ? -1 : info.getWaitedCount() + info.getBlockedCount();
            return new Activity(threads.getThreadCpuTime(thread.threadId()), waits);
        }
    }

    private static final int SHARED_DEPTH = 16;
    private static final int MAX_OBJECTS = 400_000;
    private static final Duration ASKED = Duration.ofSeconds(5);
    private static final Duration PAUSE = Duration.ofSeconds(10);
    private static final int FORCED_TRIES = 3;
    private static final String DELAYED_TASK = "java.util.concurrent.DelayScheduler$ScheduledForkJoinTask";
    private static final int MAX_WRAPPERS = 5;
    private static final long POLL_MS = 50;
    // A thread that only waits for this long has nothing halfway.
    private static final long IDLE_MS = 2_000;
    private static final long WATCHED_MS = 400;
    private static final long RENEWAL_MS = 300;
    private static final long LOCK_NS = 100_000_000;

    private final Ownership owner;
    private final Memory memory = new Memory();
    // By identity, as even comparing would run code of a plugin that is already off.
    private final Set<AutoCloseable> resources = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Object> noted = Collections.newSetFromMap(new IdentityHashMap<>());
    private Set<Object> shared = Set.of();
    private Set<String> ownNames;
    private final Set<Thread> excluded = Collections.newSetFromMap(new IdentityHashMap<>());

    PluginThreads(Ownership owner, Collection<Thread> excluded) {
        this(owner, excluded, List.of());
    }

    /** Noted is what is known to be of the plugins, however it looks. */
    PluginThreads(Ownership owner, Collection<Thread> excluded, Collection<?> noted) {
        this.owner = owner;
        this.noted.addAll(noted);
        this.excluded.addAll(excluded);
        this.excluded.add(Thread.currentThread());
    }

    /**
     * Closes databases and files that the plugins left open, which a new copy could not open.
     * Call it when nothing of them runs any more.
     */
    List<String> closeResources() {
        List<String> closed = new ArrayList<>();
        // A pool closes its connections and a database its files, so the outer ones go first.
        List<AutoCloseable> ordered = new ArrayList<>(resources);
        ordered.sort(Comparator.comparingInt(PluginThreads::rank));
        for (AutoCloseable resource : ordered) {
            try {
                boolean isOpen =
                        switch (resource) {
                            case Connection connection -> !connection.isClosed();
                            case Channel channel -> channel.isOpen();
                            case Socket socket -> !socket.isClosed();
                            default -> !Boolean.TRUE.equals(isClosed(resource));
                        };
                if (isOpen && !shared.contains(resource)) {
                    resource.close();
                    closed.add(resource.getClass().getSimpleName());
                }
            } catch (Exception | Error e) {
                // Broken already, or in a state where it cannot be closed.
            }
        }
        resources.clear();
        return closed;
    }

    private static int rank(AutoCloseable resource) {
        return switch (resource) {
            case DataSource pool -> 0;
            case Connection connection -> 1;
            default -> 2;
        };
    }

    private static boolean isResource(Object value) {
        return value instanceof Connection
                || value instanceof DataSource && value instanceof AutoCloseable
                || value instanceof FileChannel
                || value instanceof SocketChannel
                || value instanceof Socket;
    }

    /** Pools say it, but each kind in its own class. */
    private static Object isClosed(Object pool) {
        try {
            return pool.getClass().getMethod("isClosed").invoke(pool);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /**
     * The executors and timers the plugins hold. Many forget them when they are disabled, even
     * with threads still in them, so it has to look before that.
     */
    List<Object> sources(Collection<?> plugins) {
        List<Object> sources = new ArrayList<>();
        forEachSource(plugins, Set.of(), sources::add);
        return sources;
    }

    /**
     * Lets idle pool threads end and be made again. The JVM compiles code of a plugin into the
     * loop that each of them runs, and only leaving that loop lets go of it.
     */
    static void renewIdle() throws InterruptedException {
        PluginThreads threads = new PluginThreads(new Ownership(List.of()), List.of());
        Set<ThreadPoolExecutor> pools = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Thread thread : Threads.all()) {
            if (threads.source(thread) instanceof ThreadPoolExecutor pool && !pool.isShutdown()) {
                pools.add(pool);
            }
        }
        Map<ThreadPoolExecutor, long[]> settings = new IdentityHashMap<>();
        for (ThreadPoolExecutor pool : pools) {
            settings.put(pool, new long[] {pool.getCorePoolSize(), pool.getKeepAliveTime(TimeUnit.NANOSECONDS)});
        }
        try {
            for (ThreadPoolExecutor pool : pools) {
                pool.setKeepAliveTime(1, TimeUnit.MILLISECONDS);
                pool.setCorePoolSize(0);
            }
            Thread.sleep(RENEWAL_MS);
        } finally {
            settings.forEach((pool, before) -> {
                pool.setCorePoolSize((int) before[0]);
                pool.setKeepAliveTime(before[1], TimeUnit.NANOSECONDS);
            });
        }
    }

    Outcome end(Collection<?> plugins, Collection<?> serverRoots, Duration grace, boolean force)
            throws InterruptedException {
        shared = shared(serverRoots);
        List<Closing> closing = closeSources(plugins, shared);
        endTimers();
        closeForgotten(closing);
        List<Thread> threads = find();
        for (Thread thread : threads) {
            Object source = source(thread);
            // A shared one goes on without the plugin; only the thread that is stuck in it has to end.
            if (source != null && !shared.contains(source) && closing.stream().noneMatch(other -> other.source == source)) {
                close(source, closing);
            }
        }
        int total = threads.size();
        Map<Thread, Activity> before = new IdentityHashMap<>();
        threads.forEach(thread -> before.put(thread, Activity.of(thread)));
        long start = System.nanoTime();
        waitFor(closing, threads, grace, true);
        // One that did nothing all this time has nothing halfway, so ending it is no risk.
        Set<Thread> asleep = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean isEnough = System.nanoTime() - start > WATCHED_MS * 1_000_000;
        before.forEach((thread, activity) -> {
            if (isEnough && !isBusy(thread) && activity.equals(Activity.of(thread))) {
                asleep.add(thread);
            }
        });

        closing.forEach(source -> source.now.run());
        threads = find();
        threads.forEach(Thread::interrupt);
        waitFor(closing, threads, ASKED, false);

        Set<String> forced = new TreeSet<>();
        if (force) {
            // Some loops catch even this error and go on, hence the insistence.
            for (int i = 0; i < FORCED_TRIES && threads.stream().anyMatch(this::isOurs); i++) {
                for (Thread thread : threads) {
                    if (isOurs(thread) && waitForPause(thread) && stop(thread) && !asleep.contains(thread)) {
                        forced.add(thread.getName());
                    }
                }
                waitFor(List.of(), threads, Duration.ofSeconds(1), false);
                // Some libraries start another one as soon as theirs ends.
                threads = find();
            }
        }
        Set<String> alive = running().alive();
        resetContextLoaders();
        return new Outcome(Math.max(0, total - forced.size() - alive.size()), forced, alive);
    }

    /** Tries again with what did not end, now that its files and connections are closed. */
    Outcome endAgain(Outcome first, boolean force) throws InterruptedException {
        List<Thread> threads = find();
        threads.forEach(Thread::interrupt);
        waitFor(List.of(), threads, ASKED, false);
        Set<String> forced = new TreeSet<>(first.forced());
        for (Thread thread : force ? find() : List.<Thread>of()) {
            if (waitForPause(thread) && stop(thread)) {
                forced.add(thread.getName());
            }
        }
        waitFor(List.of(), find(), Duration.ofSeconds(1), false);
        Set<String> alive = running().alive();
        forced.removeAll(alive);
        return new Outcome(first.finished() + first.alive().size() - alive.size(), forced, alive);
    }

    /** What has not ended by now. */
    Outcome running() {
        Set<String> alive = new TreeSet<>();
        for (Thread thread : find()) {
            alive.add(thread.getName());
        }
        return new Outcome(0, Set.of(), alive);
    }

    /**
     * Ends the thread with an error. One that waits for a condition gave its lock back meanwhile,
     * and would fail again when it releases what it does not have, which hides the first error.
     * So it gets the lock first.
     */
    private boolean stop(Thread thread) throws InterruptedException {
        Object blocker = LockSupport.getBlocker(thread);
        boolean isCondition = blocker != null
                && blocker.getClass().getName().endsWith("AbstractQueuedSynchronizer$ConditionObject");
        if (!isCondition
                || !(field(blocker, "this$0") instanceof AbstractQueuedSynchronizer lock)
                || !lock.getClass().getName().startsWith("java.util.concurrent.locks.ReentrantLock$")
                || !lock.tryAcquireNanos(1, LOCK_NS)) {
            return Jvm.stop(thread, new ThreadDeath());
        }
        setOwner(lock, thread);
        boolean isStopped = Jvm.stop(thread, new ThreadDeath());
        if (!isStopped) {
            setOwner(lock, Thread.currentThread());
            lock.release(1);
        }
        return isStopped;
    }

    private void setOwner(AbstractQueuedSynchronizer lock, Thread owner) {
        Object[] values = memory.values(lock);
        for (int i = 0; i < values.length; i++) {
            if (memory.name(lock, i).equals("exclusiveOwnerThread")) {
                memory.write(lock, i, owner);
            }
        }
    }

    /** Pools that nobody holds any more, with work of the plugin still waiting in them. */
    private void closeForgotten(List<Closing> closing) {
        for (Thread thread : Threads.all()) {
            // Those the plugin made are found with their threads.
            if (source(thread) instanceof ThreadPoolExecutor pool && !isMadeByUs(pool)) {
                closeForgotten(pool, closing);
            }
        }
    }

    private void closeForgotten(ThreadPoolExecutor pool, List<Closing> closing) {
        List<Runnable> ours = pool.getQueue().stream().filter(this::isOurWork).toList();
        if (shared.contains(pool)) {
            // Others go on using it, but without the work of the plugin.
            ours.forEach(pool::remove);
        } else if ((isMadeByUs(pool) || !ours.isEmpty()) && !pool.isTerminated()) {
            // One that takes no more work still waits for what it had, even for hours.
            close(pool, closing);
        }
    }

    /**
     * Ends the work that lives only in the memory of a thread, where nothing leads to it. The
     * whole memory has to be searched for it, and that pauses the server.
     */
    void endHidden(Collection<?> serverRoots) throws InterruptedException {
        shared = shared(serverRoots);
        List<Closing> closing = new ArrayList<>();
        for (Object found : Jvm.instances(PluginThreads::isKeeper)) {
            if (found instanceof ThreadPoolExecutor pool) {
                closeForgotten(pool, closing);
            } else if (found instanceof ScheduledFuture<?> task && isOurWork(task)) {
                // What CompletableFuture leaves for later.
                task.cancel(false);
            }
        }
        closing.forEach(source -> source.now.run());
        List<Thread> threads = find();
        threads.forEach(Thread::interrupt);
        waitFor(closing, threads, ASKED, false);
    }

    private static boolean isKeeper(Class<?> type) {
        return ThreadPoolExecutor.class.isAssignableFrom(type) || type.getName().equals(DELAYED_TASK);
    }

    private boolean isOurWork(Object task) {
        return isOurWork(task, 0);
    }

    /** Java wraps the work it is given, sometimes more than once. */
    private boolean isOurWork(Object work, int depth) {
        if (owner.owns(work)) {
            return true;
        }
        // These lead to work of others that has only something to do with this one.
        boolean isShared = work instanceof Executor || work instanceof CompletableFuture<?> || work instanceof Thread;
        // Each of these also leads to the next one in the line, which may be of anybody.
        boolean isNext = depth > 0 && work != null && work.getClass().getName().equals(DELAYED_TASK);
        if (work == null
                || isShared
                || isNext
                || depth == MAX_WRAPPERS
                || !work.getClass().getName().startsWith("java.util.concurrent.")) {
            return false;
        }
        for (Object inner : memory.values(work)) {
            if (isOurWork(inner, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /** Executors and timers the rest of the server uses, which a plugin may also hold. */
    private Set<Object> shared(Collection<?> serverRoots) {
        List<Object> roots = Walker.staticRoots(Jvm.loadedClasses(), type -> !owner.owns(type));
        // A thread knows the pool it works for, but that does not mean that others use the pool.
        serverRoots.stream().filter(root -> !(root instanceof Thread)).forEach(roots::add);
        Set<Object> shared = Collections.newSetFromMap(new IdentityHashMap<>());
        new Walker(new Memory()).walk(roots, SHARED_DEPTH, Integer.MAX_VALUE, (holder, index, value) -> {
            boolean isSource = value instanceof ExecutorService
                    || value instanceof HttpClient
                    || value instanceof Timer
                    || isResource(value);
            // What the plugin made is its own, wherever the server mentions it.
            if (isSource && !isMadeByUs(value)) {
                shared.add(value);
            }
            return !owner.owns(value);
        });
        return shared;
    }

    /** Stops the executors and timers the plugins hold from taking more work. */
    private List<Closing> closeSources(Collection<?> plugins, Set<Object> shared) {
        List<Closing> closing = new ArrayList<>();
        forEachSource(plugins, shared, source -> {
            if (source instanceof Timer timer) {
                timer.cancel();
            } else if (source != ForkJoinPool.commonPool()) {
                close(source, closing);
            }
        });
        return closing;
    }

    private void forEachSource(Collection<?> plugins, Set<Object> shared, Consumer<Object> action) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.addAll(shared);
        int limit = shared.size() + MAX_OBJECTS;
        Deque<Object> pending = new ArrayDeque<>(plugins);
        pending.addAll(Walker.staticRoots(Jvm.loadedClasses(), owner::owns));
        while (!pending.isEmpty() && seen.size() < limit) {
            Object holder = pending.poll();
            if (!seen.add(holder)) {
                continue;
            }
            for (Object value : memory.values(holder)) {
                if (value == null || seen.contains(value)) {
                    continue;
                }
                if (value instanceof ExecutorService || value instanceof HttpClient || value instanceof Timer) {
                    seen.add(value);
                    action.accept(value);
                } else if (isResource(value)) {
                    resources.add((AutoCloseable) value);
                    pending.add(value);
                } else if (owner.owns(value) && !(value instanceof ClassLoader) && !(value instanceof Class<?>)
                        || value instanceof Object[]
                        || value.getClass().getName().startsWith("java.util.")) {
                    pending.add(value);
                }
            }
        }
    }

    /** Timers that nobody but their own thread knows, found by the tasks they wait to run. */
    private void endTimers() {
        for (Thread thread : Threads.all()) {
            if (!thread.getClass().getName().equals("java.util.TimerThread") || excluded.contains(thread)) {
                continue;
            }
            Object queue = field(thread, "queue");
            if (queue == null) {
                continue;
            }
            synchronized (queue) {
                List<Object> tasks = new ArrayList<>(Arrays.asList(memory.values(field(queue, "queue"))));
                tasks.removeIf(Objects::isNull);
                List<Object> owned = tasks.stream().filter(owner::owns).toList();
                owned.forEach(task -> ((TimerTask) task).cancel());
                if (!owned.isEmpty() && owned.size() == tasks.size()) {
                    cancelTimer(thread, queue);
                }
            }
        }
    }

    /** What Timer.cancel does, for when there is no Timer to ask. */
    private static void cancelTimer(Thread thread, Object queue) {
        try {
            Memory.lookup()
                    .findVarHandle(thread.getClass(), "newTasksMayBeScheduled", boolean.class)
                    .set(thread, false);
            Memory.lookup()
                    .findVirtual(queue.getClass(), "clear", MethodType.methodType(void.class))
                    .invoke(queue);
            queue.notifyAll();
        } catch (Throwable e) {
            throw new IllegalStateException("Could not end the timer " + thread.getName(), e);
        }
    }

    private static void close(Object source, List<Closing> closing) {
        try {
            switch (source) {
                case ExecutorService executor -> {
                    executor.shutdown();
                    closing.add(new Closing(source, executor::isTerminated, executor::shutdownNow));
                }
                // Its thread lives as long as somebody could still make a request.
                case HttpClient client -> {
                    client.shutdown();
                    closing.add(new Closing(source, client::isTerminated, client::shutdownNow));
                }
                default -> {}
            }
        } catch (RuntimeException e) {
            // Some libraries hand out executors that refuse to be closed.
        }
    }

    private void waitFor(List<Closing> closing, List<Thread> threads, Duration limit, boolean leaveIdle)
            throws InterruptedException {
        long start = System.nanoTime();
        long lastBusy = start;
        while (System.nanoTime() - start < limit.toNanos()) {
            boolean pending = false;
            boolean busy = false;
            for (Closing source : closing) {
                pending |= !source.isDone.getAsBoolean();
            }
            for (Thread thread : threads) {
                if (isOurs(thread)) {
                    pending = true;
                    busy |= isBusy(thread);
                }
            }
            if (!pending) {
                return;
            }
            long now = System.nanoTime();
            if (busy) {
                lastBusy = now;
            } else if (leaveIdle && now - lastBusy > IDLE_MS * 1_000_000) {
                return;
            }
            Thread.sleep(POLL_MS);
        }
    }

    /**
     * Waits until the thread sleeps or waits, which in a loop is the gap between rounds. One
     * that never pauses is only spared while it writes, and one that never stops writing is
     * left alone.
     */
    private static boolean waitForPause(Thread thread) throws InterruptedException {
        long end = System.nanoTime() + PAUSE.toNanos();
        while (thread.isAlive() && isBusy(thread)) {
            if (System.nanoTime() > end) {
                return !isWriting(thread.getStackTrace());
            }
            Thread.sleep(1);
        }
        return thread.isAlive();
    }

    private static boolean isBusy(Thread thread) {
        StackTraceElement[] stack = thread.getStackTrace();
        return switch (thread.getState()) {
            case RUNNABLE, BLOCKED -> !isListening(stack) || isWriting(stack);
            default -> isWriting(stack);
        };
    }

    /** Waiting for the network counts as running for Java. */
    private static boolean isListening(StackTraceElement[] stack) {
        if (stack.length == 0) {
            return false;
        }
        String top = stack[0].getClassName();
        return top.equals("sun.nio.ch.WEPoll")
                || top.equals("sun.nio.ch.EPoll")
                || (top.equals("sun.nio.ch.Net") && stack[0].getMethodName().equals("accept"));
    }

    /** Whether the thread is in the middle of writing to a file or a database. */
    static boolean isWriting(StackTraceElement[] stack) {
        for (StackTraceElement frame : stack) {
            String type = frame.getClassName();
            String method = frame.getMethodName();
            boolean isFile = type.startsWith("java.io.FileOutputStream")
                    || type.startsWith("java.io.RandomAccessFile")
                    || type.startsWith("sun.nio.ch.FileChannelImpl")
                    || type.startsWith("java.nio.file.Files");
            if (isFile && (method.startsWith("write") || method.startsWith("force") || method.startsWith("move"))) {
                return true;
            }
            boolean isDatabase = type.contains(".jdbc") || type.startsWith("org.h2.") || type.startsWith("com.mysql.cj.");
            if (isDatabase && (method.startsWith("execute") || method.equals("commit"))) {
                return true;
            }
        }
        return false;
    }

    private List<Thread> find() {
        List<Thread> found = new ArrayList<>();
        for (Thread thread : Threads.all()) {
            if (isOurs(thread)) {
                found.add(thread);
            }
        }
        return found;
    }

    private boolean isOurs(Thread thread) {
        if (!thread.isAlive() || excluded.contains(thread)) {
            return false;
        }
        if (owner.owns(thread) || noted.contains(thread)) {
            return true;
        }
        if (isServerThread(thread)) {
            return false;
        }
        // An idle thread runs nothing of the plugin, but was started for it.
        if (owner.owns(task(thread)) || isMadeByUs(source(thread))) {
            return true;
        }
        if (thread.isVirtual()) {
            return runsOurs(thread);
        }
        for (Class<?> type : Jvm.runningClasses(thread)) {
            if (owner.owns(type)) {
                return true;
            }
        }
        return false;
    }

    /** Of the virtual ones, only the names of what they run can be known. */
    private boolean runsOurs(Thread thread) {
        if (ownNames == null) {
            ownNames = new HashSet<>();
            for (Class<?> type : Jvm.loadedClasses()) {
                if (owner.owns(type)) {
                    ownNames.add(type.getName());
                }
            }
        }
        return Arrays.stream(thread.getStackTrace())
                .anyMatch(frame -> ownNames.contains(frame.getClassName()));
    }

    private Object task(Thread thread) {
        if (thread.isVirtual()) {
            return field(field(field(thread, "cont"), "target"), "val$task");
        }
        Object holder = field(thread, "holder");
        return holder == null ? null : field(holder, "task");
    }

    /** The pool or the web client that a thread works for, when it has one of the usual kind. */
    private Object source(Thread thread) {
        if (thread.getClass().getName().equals("jdk.internal.net.http.HttpClientImpl$SelectorManager")) {
            return field(thread, "owner");
        }
        if (thread instanceof ForkJoinWorkerThread worker) {
            return worker.getPool();
        }
        Object task = task(thread);
        boolean isWorker =
                task != null && task.getClass().getName().equals("java.util.concurrent.ThreadPoolExecutor$Worker");
        return isWorker ? field(task, "this$0") : null;
    }

    private boolean isMadeByUs(Object source) {
        return owner.owns(source) || noted.contains(source) || switch (source) {
            case ThreadPoolExecutor pool -> owner.owns(pool.getThreadFactory());
            case ForkJoinPool pool ->
                pool != ForkJoinPool.commonPool()
                        && (owner.owns(pool.getFactory()) || owner.owns(pool.getUncaughtExceptionHandler()));
            case HttpClient client -> {
                Executor executor = client.executor().orElse(null);
                Object inner = executor == null ? field(field(client, "delegatingExecutor"), "delegate") : executor;
                yield owner.owns(executor) || isMadeByUs(unwrapped(inner));
            }
            case null, default -> false;
        };
    }

    /** Java hands out some pools inside others that only show part of them. */
    private Object unwrapped(Object executor) {
        boolean isWrapper = executor != null
                && executor.getClass().getName().startsWith("java.util.concurrent.Executors$");
        return isWrapper ? unwrapped(field(executor, "e")) : executor;
    }

    private Object field(Object object, String name) {
        if (object == null) {
            return null;
        }
        Object[] values = memory.values(object);
        for (int i = 0; i < values.length; i++) {
            if (memory.name(object, i).equals(name)) {
                return values[i];
            }
        }
        return null;
    }

    /** Threads that run a plugin's code now and then, but that the server cannot lose. */
    private static boolean isServerThread(Thread thread) {
        String type = thread.getClass().getName();
        return type.startsWith("io.netty.")
                || type.startsWith("net.minecraft.")
                || type.startsWith("ca.spottedleaf.")
                || thread.getName().startsWith("Worker-Main")
                || thread.getName().startsWith("Netty ");
    }

    /** Shared threads started by the plugin remember its loader, which would keep it in memory. */
    private void resetContextLoaders() {
        for (Thread thread : Threads.all()) {
            if (owner.owns(thread.getContextClassLoader())) {
                thread.setContextClassLoader(ClassLoader.getSystemClassLoader());
            }
        }
    }
}
