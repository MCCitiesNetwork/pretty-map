package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.steps.ToRead;

/**
 * Knows when to read everything again, and which looks may show what they find. {@link #isDue} and
 * {@link #takeShown} are for one thread, all else for any.
 *
 * <p>When changes are held back, they show at whole multiples of that time on the clock. Counted from a change, or from the start,
 * the moment would tell something.
 */
final class Looks {

    private static final long MILLISECONDS = 1000;
    /** Lands tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;

    private final ToRead<Object> toRead = new ToRead<>(LOOKS_AFTER_CHANGE, 1);
    /** The last one. */
    private volatile ToRead.Look<Object> look;
    private volatile boolean showsNext = true;
    /** Which multiple of the time between was the last. */
    private long lastTime = Long.MIN_VALUE;

    void change() {
        this.toRead.changeAnything();
    }

    /** For what must not wait: the first picture, and what the owner of the server has changed. */
    void showAtOnce() {
        this.showsNext = true;
        change();
    }

    /**
     * Everything is read again soon.
     *
     * @param wasShown whether the one that failed was to show what it found. Then that one does
     */
    void failed(boolean wasShown) {
        if (wasShown) {
            this.showsNext = true;
        }
        this.toRead.failed();
    }

    /** What the last look has found shows, or may not show yet. */
    void succeeded() {
        this.toRead.succeeded(this.look);
    }

    /**
     * Ask once in each tick, and look when this says so. That is at most once a second.
     *
     * @param isFree         whether the last look has ended and what it found shows
     * @param secondsBetween how often to look when nothing changes
     * @param secondsHeld    how long changes are held back, or 0
     * @param now            the time in milliseconds
     */
    boolean isDue(boolean isFree, int secondsBetween, int secondsHeld, long now) {
        if (secondsHeld > 0 && now / (secondsHeld * MILLISECONDS) != this.lastTime) {
            this.lastTime = now / (secondsHeld * MILLISECONDS);
            // Looks then, not only with the next change, which would show at once
            showAtOnce();
        }
        ToRead.Look<Object> next = this.toRead.next(isFree, secondsBetween);
        if (next != null) {
            this.look = next;
        }
        return next != null;
    }

    /** Whether all that the look finds may show. Ask once before each look: the one after it may not. */
    boolean takeShown(int secondsHeld) {
        boolean shows = this.showsNext || secondsHeld == 0;
        this.showsNext = false;
        return shows;
    }
}
