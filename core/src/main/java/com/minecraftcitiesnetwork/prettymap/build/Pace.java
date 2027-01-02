package com.minecraftcitiesnetwork.prettymap.build;

/** Keeps work to its share of the time: whoever has worked has to rest. All times are in nanoseconds. */
final class Pace {

    private static final int WHOLE = 100;

    /** When the work began that has not been rested for yet. */
    private long since;
    private long work;

    /**
     * Notes work. When the rest for earlier work is not over yet, this adds to it.
     *
     * @param start   when it began
     * @param work    how much time of the processor it took, on all threads together
     * @param percent the share of one core that work may take
     */
    void add(long start, long work, int percent) {
        if (left(start, percent) <= 0) {
            this.since = start;
            this.work = 0;
        }
        this.work += work;
    }

    /** How long the rest still takes. Zero or less when it is over. */
    long left(long now, int percent) {
        return this.work == 0 ? 0 : this.work * WHOLE / percent - (now - this.since);
    }
}
