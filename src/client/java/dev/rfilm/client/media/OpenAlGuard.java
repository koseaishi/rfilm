package dev.rfilm.client.media;

import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/// Keeps media audio threads from touching OpenAL while the game destroys its context (on quit, and when the audio
/// device changes). Every OpenAL call made off the sound engine's thread goes through [#call], which holds a
/// read lock; the game takes the write lock before destroying the context and marks it lost. Calls after that throw
/// [ContextLost] instead of reaching a dead context (which crashes the JVM).
///
/// The lock is only held for the OpenAL calls themselves, never while waiting on ffmpeg, so destroying the context
/// never waits for a stalled stream.
public final class OpenAlGuard {
    private static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock();
    private static volatile int generation;
    private static volatile boolean available = true;

    private OpenAlGuard() {
    }

    public static final class ContextLost extends RuntimeException {
        ContextLost() {
            super("OpenAL context lost", null, false, false);
        }
    }

    public static int generation() {
        return generation;
    }

    public static boolean available() {
        return available;
    }

    public static <T> T call(int expectedGeneration, Supplier<T> calls) {
        LOCK.readLock().lock();
        try {
            if (!available || generation != expectedGeneration) {
                throw new ContextLost();
            }
            return calls.get();
        } finally {
            LOCK.readLock().unlock();
        }
    }

    public static void run(int expectedGeneration, Runnable calls) {
        call(expectedGeneration, () -> {
            calls.run();
            return null;
        });
    }

    public static void contextClosing() {
        LOCK.writeLock().lock();
        try {
            available = false;
            generation++;
        } finally {
            LOCK.writeLock().unlock();
        }
    }

    public static void contextOpened() {
        available = true;
    }
}
