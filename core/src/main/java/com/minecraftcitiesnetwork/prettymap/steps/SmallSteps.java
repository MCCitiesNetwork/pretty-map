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

        /** Only after {@link #beginFirst}: called at the end of each tick in which it was not finished, also when it had no time at all. */
        default void waitForNextTick() {
        }
    }

    /** What {@link #beginFirst} may use of it while others wait. */
    private static final long WORK_OF_THE_FIRST = WORK / 2;

    private final ObjIntConsumer<Runnable> later;
    private final LongSupplier clock;
    private final Deque<Work> first = new ArrayDeque<>();
    private final Deque<Work> waiting = new ArrayDeque<>();
    private boolean isPlanned;
    private boolean isWorking;
    private boolean isStopped;
    private int goes;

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
        add(this.waiting, work);
    }

    /** For what must not wait for others, such as where players are. They still get half of the time, so it should be short. */
    public void beginFirst(@NotNull Work work) {
        add(this.first, work);
    }

    /** Another number in each tick. What a work has found out while it was the same one cannot have changed since. */
    public int goes() {
        return this.goes;
    }

    /** Forgets all work, also what somebody begins from now on, as each holds on to all that its module has. */
    public void stop() {
        this.isStopped = true;
        this.first.clear();
        this.waiting.clear();
    }

    private void add(@NotNull Deque<Work> to, @NotNull Work work) {
        if (!this.isStopped) {
            to.addLast(work);
            plan(0);
        }
    }

    /** Not from inside a step: that would be another millisecond in the same tick. */
    private void plan(int ticks) {
        if (!this.isPlanned && !this.isWorking) {
            this.isPlanned = true;
            this.later.accept(this::work, ticks);
        }
    }

    private void work() {
        this.isPlanned = false;
        this.isWorking = true;
        this.goes++;
        long begin = this.clock.getAsLong();
        try {
            workOn(this.first, begin + (this.waiting.isEmpty() ? WORK : WORK_OF_THE_FIRST));
            workOn(this.waiting, begin + WORK);
        } finally {
            this.isWorking = false;
            if (!this.first.isEmpty() || !this.waiting.isEmpty()) {
                plan(1);
            }
            this.first.forEach(Work::waitForNextTick);
        }
    }

    /** At least one step, also when the time is over. */
    private void workOn(@NotNull Deque<Work> works, long end) {
        for (Work work = works.pollFirst(); work != null; work = works.pollFirst()) {
            boolean isLeft = work.goOn();
            while (isLeft && !this.isStopped && this.clock.getAsLong() < end) {
                isLeft = work.goOn();
            }
            if (isLeft && !this.isStopped) {
                // Somebody else begins the next tick, so that nobody waits for a long work of another one
                works.addLast(work);
            }
            if (this.clock.getAsLong() >= end) {
                break;
            }
        }
    }
}
