package com.minecraftcitiesnetwork.prettymap.build;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;

/** The threads that read chunks ahead. There are none while there is nothing to read. */
final class ReadThreads implements AutoCloseable {

    /** Reading is a third of the work, so two are always ahead of one thread that draws. */
    private static final int COUNT = 2;
    private static final long KEEP_SECONDS = 5;
    private static final long STOP_SECONDS = 2;

    private final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
    private final AtomicLong worked = new AtomicLong();
    private final ThreadPoolExecutor threads = new ThreadPoolExecutor(COUNT, COUNT, KEEP_SECONDS, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            Thread.ofPlatform().name("PrettyMap reader").priority(Thread.MIN_PRIORITY).daemon().factory());

    ReadThreads() {
        this.threads.allowCoreThreadTimeOut(true);
    }

    /** @param builders how many patches are built at once. As many threads keep ahead of them */
    void keepAheadOf(int builders) {
        int count = Math.max(COUNT, builders);
        if (count > this.threads.getMaximumPoolSize()) {
            this.threads.setMaximumPoolSize(count);
        }
        this.threads.setCorePoolSize(count);
        this.threads.setMaximumPoolSize(count);
    }

    <T> @NotNull Future<T> submit(@NotNull Callable<T> work) {
        return this.threads.submit(() -> {
            long start = this.clock.getCurrentThreadCpuTime();
            try {
                return work.call();
            } finally {
                this.worked.addAndGet(this.clock.getCurrentThreadCpuTime() - start);
            }
        });
    }

    /** The processor time that all of them have taken so far, in nanoseconds. */
    long worked() {
        return this.worked.get();
    }

    /** Lets them end the chunk they are at, and nothing more. Interrupting them would shut the files they read. */
    @Override
    public void close() {
        this.threads.getQueue().clear();
        this.threads.shutdown();
        try {
            this.threads.awaitTermination(STOP_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
