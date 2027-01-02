package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;

/**
 * Tells open pages what time it is in a world, and how fast it goes there. They let their own clock run after that, so they only
 * hear of it again when that would be wrong: somebody slept or set the time, it stands still, or the server is slow. Some servers
 * have longer days, so the speed is measured.
 */
public final class WorldClock {

    /** No module can have this name for its part. */
    private static final String PART = ":time";
    private static final long DAY = 24_000;
    private static final double TICK = TimeUnit.MILLISECONDS.toNanos(50);
    /** Nobody sees on the map that it is so many ticks later. */
    private static final long UNSEEN = 100;
    /** The speed is that of the last so many looks. */
    private static final int LOOKS = 30;
    /** So little beside the usual speed is only how evenly the server ticks. */
    private static final double UNEVEN = .02;

    /** @param passed how many ticks went by since the first look, over all days */
    private record Look(long passed, long nanos) {
    }

    private final Deque<Look> looks = new ArrayDeque<>();
    private long last = -1;
    private long passed;
    private boolean hasJumped;
    private long told;
    private long toldAt;
    /** In ticks for each tick of a server that keeps up. */
    private double speed = 1;

    /**
     * Call this about once a second, always on the same thread.
     *
     * @param time  the time of day, in ticks
     * @param nanos a clock that never jumps
     */
    public void hear(long time, long nanos, @NotNull LiveFeed feed) {
        boolean isFirst = this.last < 0;
        look(time, nanos, isFirst);
        double off = Math.IEEEremainder(time - this.told - this.speed * ((nanos - this.toldAt) / TICK), DAY);
        if (isFirst || Math.abs(off) > UNSEEN) {
            measure();
            this.told = time;
            this.toldAt = nanos;
            feed.send(PART, news(time), () -> news(time));
        } else {
            // Whoever comes now shall not hear what time it was a while ago
            feed.greet(PART, () -> news(time));
        }
    }

    private void look(long time, long nanos, boolean isFirst) {
        if (!isFirst) {
            long step = Math.round(Math.IEEEremainder(time - this.last, DAY));
            this.passed += step;
            boolean isJump = Math.abs(step - this.speed * ((nanos - this.looks.getLast().nanos) / TICK)) > UNSEEN;
            // Twice in a row it is no jump, but how fast it goes
            this.hasJumped = isJump && !this.hasJumped;
            if (this.hasJumped) {
                this.looks.clear();
            }
        }
        this.last = time;
        this.looks.add(new Look(this.passed, nanos));
        if (this.looks.size() > LOOKS) {
            this.looks.remove();
        }
    }

    /** After a jump there is nothing to measure yet, so it goes on as before. */
    private void measure() {
        Look first = this.looks.getFirst();
        Look now = this.looks.getLast();
        if (now.nanos > first.nanos) {
            double measured = Math.max(0, (now.passed - first.passed) * TICK / (now.nanos - first.nanos));
            this.speed = Math.abs(measured - 1) < UNEVEN ? 1 : Math.round(measured * 10_000) / 10_000.0;
            // It may be another speed since a moment ago, which only later looks show
            this.looks.clear();
            this.looks.add(now);
        }
    }

    private @NotNull String news(long time) {
        return "{\"time\":" + time + ",\"speed\":" + this.speed + "}";
    }
}
