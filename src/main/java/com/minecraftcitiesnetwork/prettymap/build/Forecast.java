package com.minecraftcitiesnetwork.prettymap.build;

import java.util.ArrayDeque;
import java.util.Deque;

/** How long the rest will probably take, from how quickly it went in the last minutes. What is far out is often empty and goes quicker, so it is only a rough guess. */
final class Forecast {

    static final long UNKNOWN = -1;
    private static final long LOOK_EVERY = 5_000;
    private static final long LOOK_BACK = 300_000;
    /** Sooner than that it would be a wild guess. */
    private static final long AT_LEAST = 20_000;

    private record Look(long at, int left) {
    }

    private final Deque<Look> looks = new ArrayDeque<>();

    /**
     * @param left how much is left now
     * @return so many milliseconds it will take, or {@link #UNKNOWN}
     */
    long after(long now, int left) {
        if (left == 0 || !this.looks.isEmpty() && left > this.looks.getLast().left) {
            forget();
        }
        if (left == 0) {
            return 0;
        }
        if (this.looks.isEmpty() || now - this.looks.getLast().at >= LOOK_EVERY) {
            this.looks.add(new Look(now, left));
            while (now - this.looks.getFirst().at > LOOK_BACK) {
                this.looks.removeFirst();
            }
        }
        Look first = this.looks.getFirst();
        int drawn = first.left - left;
        return drawn <= 0 || now - first.at < AT_LEAST ? UNKNOWN : Math.round((double) (now - first.at) * left / drawn);
    }

    /** What was before says nothing about what comes, such as after a pause. */
    void forget() {
        this.looks.clear();
    }
}
