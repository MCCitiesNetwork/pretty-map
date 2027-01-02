package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** The ticks of a server that is not there, for tests. Time passes only when somebody says so. */
public final class Ticks {

    /** What all work together may take of each tick, in nanoseconds. */
    public static final long WORK = SmallSteps.WORK;

    private final Deque<Runnable> now = new ArrayDeque<>();
    private final List<Runnable> next = new ArrayList<>();
    private final SmallSteps steps = new SmallSteps(this::plan, () -> this.time);
    private long time;

    public @NotNull SmallSteps steps() {
        return this.steps;
    }

    /** What calls this took so many nanoseconds. */
    public void take(long nanoseconds) {
        this.time += nanoseconds;
    }

    /** As the server does it: what a task plans without a delay still runs in the same tick. */
    public void plan(@NotNull Runnable task, int ticks) {
        if (ticks == 0) {
            this.now.add(task);
        } else {
            this.next.add(task);
        }
    }

    /** One tick. */
    public void pass() {
        this.now.addAll(this.next);
        this.next.clear();
        while (!this.now.isEmpty()) {
            this.now.removeFirst().run();
        }
    }

    public boolean isPlanned() {
        return !this.now.isEmpty() || !this.next.isEmpty();
    }
}
