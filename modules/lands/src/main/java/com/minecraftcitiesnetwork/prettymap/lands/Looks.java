package com.minecraftcitiesnetwork.prettymap.lands;

/** Knows when to read everything again. {@link #change} may be called on any thread, all else on one. */
final class Looks {

    private static final int TICKS_IN_SECOND = 20;
    /** Lands tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;

    private volatile boolean isChanged;
    private int looksToTake = 1;
    private int ticksSinceLook = TICKS_IN_SECOND;

    void change() {
        this.isChanged = true;
    }

    /**
     * Ask once in each tick, and look when this says so. That is at most once a second.
     *
     * @param secondsBetween how often to look when nothing changes
     */
    boolean isDue(int secondsBetween) {
        this.ticksSinceLook++;
        if (this.ticksSinceLook < TICKS_IN_SECOND) {
            return false;
        }
        if (this.isChanged) {
            this.isChanged = false;
            this.looksToTake = LOOKS_AFTER_CHANGE;
        }
        if (this.looksToTake == 0 && this.ticksSinceLook < secondsBetween * TICKS_IN_SECOND) {
            return false;
        }
        this.looksToTake = Math.max(0, this.looksToTake - 1);
        this.ticksSinceLook = 0;
        return true;
    }
}
