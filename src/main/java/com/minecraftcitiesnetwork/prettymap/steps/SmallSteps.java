package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;
import java.util.function.ObjIntConsumer;
import org.jetbrains.annotations.NotNull;

/**
 * Work on the server's main thread that is made of many small steps, such as reading all that another plugin has. Everybody with
 * such work shares a millisecond of each tick, so the server never waits, however much there is to do. Main thread only.
 */
public final class SmallSteps {

    /** Of each tick, for all together, in nanoseconds. A tick has 50 milliseconds for the whole server. */
    static final long WORK = 1_000_000;

    /** What has to be done. */
    @FunctionalInterface
    public interface Work {

        /** Does one step, which should take a few microseconds. Returns whether there is another. */
        boolean goOn();
    }

    private final ObjIntConsumer<Runnable> later;
    private final LongSupplier clock;
    private final Deque<Work> waiting = new ArrayDeque<>();
    private boolean isPlanned;

    /** @param later runs something on the main thread after so many ticks. None means still in this one */
    public SmallSteps(@NotNull ObjIntConsumer<Runnable> later) {
        this(later, System::nanoTime);
    }

    SmallSteps(@NotNull ObjIntConsumer<Runnable> later, @NotNull LongSupplier clock) {
        this.later = later;
        this.clock = clock;
    }

    /** Begins still in this tick, when there is time left. */
    public void begin(@NotNull Work work) {
        this.waiting.addLast(work);
        plan(0);
    }

    private void plan(int ticks) {
        if (!this.isPlanned) {
            this.isPlanned = true;
            this.later.accept(this::work, ticks);
        }
    }

    private void work() {
        this.isPlanned = false;
        long end = this.clock.getAsLong() + WORK;
        try {
            for (Work work = this.waiting.pollFirst(); work != null; work = this.waiting.pollFirst()) {
                boolean isLeft = work.goOn();
                while (isLeft && this.clock.getAsLong() < end) {
                    isLeft = work.goOn();
                }
                if (isLeft) {
                    // Somebody else begins the next tick, so that nobody waits for a long work of another one
                    this.waiting.addLast(work);
                }
                if (this.clock.getAsLong() >= end) {
                    break;
                }
            }
        } finally {
            if (!this.waiting.isEmpty()) {
                plan(1);
            }
        }
    }
}
