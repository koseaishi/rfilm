package dev.rfilm.client.media;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/// Background threads for media work (process spawning, hashing, downloads).
public final class MediaExecutors {
    public static final ExecutorService IO = Executors.newCachedThreadPool(daemon("rfilm-io"));

    private MediaExecutors() {
    }

    public static ThreadFactory daemon(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, prefix + "-" + counter.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }
}
