package dev.drimtim.neighbour;

import dev.drimtim.smphotplug.CleanupTest.GreetListener;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/** Another plugin, in its own package because the search leaves its own objects out. */
public final class Neighbour {

    /** One of several equal things, each with something to call. */
    public static final class Slot {

        public Runnable whenChanged;
    }

    private Neighbour() {}

    public static Slot slot(Object target) {
        Slot slot = new Slot();
        slot.whenChanged = target::toString;
        return slot;
    }

    public static GreetListener wrap(Object guest) {
        return new GreetListener() {
            @Override
            public String toString() {
                return "wrapper of " + guest;
            }
        };
    }

    public static Runnable sleeper(Object guest) {
        return () -> {
            try {
                ((Callable<?>) guest).call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    public static Runnable task(Object guest) {
        return () -> guest.toString();
    }

    /** Goes on after any error, and its lock turns the first one into another. */
    public static Runnable stubbornQueue(Object guest) {
        return () -> {
            ReentrantLock lock = new ReentrantLock();
            Condition isReady = lock.newCondition();
            while (guest != null) {
                try {
                    lock.lock();
                    try {
                        isReady.await();
                    } finally {
                        lock.unlock();
                    }
                } catch (Exception e) {
                    // On purpose: this is what some libraries do.
                }
            }
        };
    }

    public static Runnable closer(Object guest, AtomicBoolean isDone) {
        return () -> isDone.set(guest != null);
    }

    /** Waits for long, but ends when it is asked to. */
    public static Runnable waiter() {
        return () -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
    }

    public static ClassValue<Object> attached(Object value) {
        return new ClassValue<>() {
            @Override
            protected Object computeValue(Class<?> type) {
                return new Object[] {value}[0];
            }
        };
    }

    public interface StateMBean {}

    public static final class State implements StateMBean {

        private final Object guest;

        public State(Object guest) {
            this.guest = guest;
        }

        @Override
        public String toString() {
            return "state of " + guest;
        }
    }

    public static Thread.UncaughtExceptionHandler handler(Object guest) {
        return (thread, error) -> guest.toString();
    }
}
