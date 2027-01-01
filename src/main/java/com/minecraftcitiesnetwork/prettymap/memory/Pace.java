package com.minecraftcitiesnetwork.prettymap.memory;

import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;

/**
 * How many pieces of work the threads of the server get in one tick, so that looking at the world stays within its little time. What they
 * take is only known afterwards, as each runs on the thread that owns the chunk, so a tick gets as many as the one before could bear.
 */
final class Pace {

    private static final int MOST = 32;

    private final long budget;
    private final AtomicLong spent = new AtomicLong();
    private int size = 1;

    /** @param budget nanoseconds for all work of one tick */
    Pace(long budget) {
        this.budget = budget;
    }

    /** How many may begin now. Once per tick, from one thread. */
    int next() {
        if (this.spent.getAndSet(0) >= this.budget) {
            this.size = 1;
            return 0;
        }
        int now = this.size;
        this.size = Math.min(MOST, now * 2);
        return now;
    }

    /** Runs a piece on the thread that owns it. */
    void run(@NotNull Runnable work) {
        long start = System.nanoTime();
        try {
            work.run();
        } finally {
            this.spent.addAndGet(System.nanoTime() - start);
        }
    }
}
