package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.store.EarlyPacker;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The threads that build several patches of new land at once, when the map may use more than one core. There are none
 * while there is nothing to build. Only the thread that draws may use this.
 */
final class BuildThreads implements AutoCloseable {

    /** Of all work on new land, so many percent are building. The rest is reading, and what the one thread does. */
    private static final int SHARE = 65;
    private static final int WHOLE = 100;
    /** Each builder takes about 100 megabytes, so there is one for each so many that the server has. */
    private static final long MEMORY_EACH = 512L << 20;
    private static final long KEEP_SECONDS = 5;
    private static final long STOP_SECONDS = 2;

    /**
     * What came out of one flight. Its pieces lie in the memory of the builder until that is given back.
     *
     * @param patch   null when it failed
     * @param failure null when it did not
     * @param worked  the processor time it took, in nanoseconds
     */
    record Built(@NotNull Flight flight, @Nullable Patch patch, @Nullable Throwable failure, long worked,
                 @NotNull Tools tools) {
    }

    /** What one patch at a time needs. Both keep their memory for the next one. */
    private record Tools(@NotNull PatchBuilder builder, @NotNull EarlyPacker packer) {
    }

    private final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
    private final ThreadPoolExecutor threads = new ThreadPoolExecutor(1, 1, KEEP_SECONDS, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            Thread.ofPlatform().name("PrettyMap builder").priority(Thread.MIN_PRIORITY).daemon().factory());
    private final Queue<Built> finished = new ConcurrentLinkedQueue<>();
    private final Runnable whenFinished;
    private final Deque<Tools> spare = new ArrayDeque<>();
    /** Patches that were handed over and did not come back yet. */
    private final Set<Flight> busy = new HashSet<>();

    /** @param whenFinished called on any thread when {@link #poll} has something new */
    BuildThreads(@NotNull Runnable whenFinished) {
        this.whenFinished = whenFinished;
        this.threads.allowCoreThreadTimeOut(true);
    }

    /** How many patches may be built at once. Below two it is not worth it: then the one thread draws all by itself. */
    static int count(int percent, int cores, long memory) {
        long wanted = Math.ceilDiv((long) percent * SHARE, WHOLE * WHOLE);
        return percent <= WHOLE ? 1 : (int) Math.clamp(Math.min(wanted, memory / MEMORY_EACH), 1, Math.max(1, cores - 1));
    }

    static int count(int percent) {
        Runtime runtime = Runtime.getRuntime();
        return count(percent, runtime.availableProcessors(), runtime.maxMemory());
    }

    int busy() {
        return this.busy.size();
    }

    /**
     * When the work began that is not counted yet: at this time, or earlier when a patch is still being built. Otherwise
     * what was done long ago would have to be rested for as if it was done only now.
     */
    long since(long start) {
        return Math.min(start, this.busy.stream().mapToLong(Flight::start).min().orElse(start));
    }

    /** @param count how many of them may work at once from now on */
    void submit(@NotNull Flight flight, @NotNull Looks looks, int count) {
        if (count > this.threads.getMaximumPoolSize()) {
            this.threads.setMaximumPoolSize(count);
        }
        this.threads.setCorePoolSize(count);
        this.threads.setMaximumPoolSize(count);
        Tools tools = this.spare.isEmpty() ? new Tools(new PatchBuilder(looks), new EarlyPacker()) : this.spare.pop();
        this.busy.add(flight);
        this.threads.execute(() -> build(flight, tools));
    }

    private void build(@NotNull Flight flight, @NotNull Tools tools) {
        long worked = this.clock.getCurrentThreadCpuTime();
        Patch patch = null;
        Throwable failure = null;
        try {
            patch = flight.build(tools.builder, tools.packer);
        } catch (RuntimeException | Error ex) {
            // The thread that draws has to hear of it, or it would wait for this patch for ever
            failure = ex;
        }
        this.finished.add(new Built(flight, patch, failure, this.clock.getCurrentThreadCpuTime() - worked, tools));
        this.whenFinished.run();
    }

    /** Null when nothing new is finished. What comes has to be given back with {@link #giveBack}. */
    @Nullable Built poll() {
        return this.finished.poll();
    }

    /** Its pieces are written, so the builder may use their memory for the next patch. */
    void giveBack(@NotNull Built built, int count) {
        this.busy.remove(built.flight);
        if (this.spare.size() + this.busy.size() < count) {
            this.spare.push(built.tools);
        }
    }

    /** Gives back the memory that only building needs. */
    void relax() {
        this.spare.clear();
    }

    /** Waits for what is being built, and throws it away. Blocks may have other numbers after this. */
    void settle() throws InterruptedException {
        while (!this.busy.isEmpty()) {
            Built built = this.finished.poll();
            if (built == null) {
                Thread.sleep(1);
            } else {
                this.busy.remove(built.flight);
            }
        }
        this.spare.clear();
    }

    /** Lets them end the patches they are at. Nobody writes those any more. */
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
