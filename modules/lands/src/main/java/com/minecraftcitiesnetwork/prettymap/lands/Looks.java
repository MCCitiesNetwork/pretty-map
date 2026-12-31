package com.minecraftcitiesnetwork.prettymap.lands;

/**
 * Knows when to read everything again, and which looks may show what they find. {@link #change}, {@link #showAtOnce} and
 * {@link #showNext} may be called on any thread, all else on one.
 *
 * <p>When changes are held back, they show at whole multiples of that time on the clock. Counted from a change, or from the start,
 * the moment would tell something.
 */
final class Looks {

    private static final int TICKS_IN_SECOND = 20;
    private static final long MILLISECONDS = 1000;
    /** Lands tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;

    private volatile boolean isChanged;
    private volatile boolean showsNext = true;
    private int looksToTake = 1;
    private int ticksSinceLook = TICKS_IN_SECOND;
    /** Which multiple of the time between was the last. */
    private long lastTime = Long.MIN_VALUE;

    void change() {
        this.isChanged = true;
    }

    /** For what must not wait: the first picture, and what the owner of the server has changed. */
    void showAtOnce() {
        this.showsNext = true;
        change();
    }

    /** For a look that was to show something and failed. */
    void showNext() {
        this.showsNext = true;
    }

    /**
     * Ask once in each tick, and look when this says so. That is at most once a second.
     *
     * @param secondsBetween how often to look when nothing changes
     * @param secondsHeld    how long changes are held back, or 0
     * @param now            the time in milliseconds
     */
    boolean isDue(int secondsBetween, int secondsHeld, long now) {
        if (secondsHeld > 0 && now / (secondsHeld * MILLISECONDS) != this.lastTime) {
            this.lastTime = now / (secondsHeld * MILLISECONDS);
            // Looks then, not only with the next change, which would show at once
            showAtOnce();
        }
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

    /** Whether all that the look finds may show. Ask once before each look: the one after it may not. */
    boolean takeShown(int secondsHeld) {
        boolean shows = this.showsNext || secondsHeld == 0;
        this.showsNext = false;
        return shows;
    }
}
