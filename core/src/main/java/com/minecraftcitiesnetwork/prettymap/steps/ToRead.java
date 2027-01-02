package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows when to read again what another plugin has: what it names after a change, at most once a second, and all of it now and then.
 * Where a look takes longer than half a second, what comes after it waits as long as it took, so nobody is busy more than half of the time.
 * After a look that failed everything is read again, at first after a second and then less and less often, so nothing that was asked
 * for is lost. {@link #next} is for one thread, all else for any.
 *
 * @param <T> what the other plugin names the things with that it changes
 */
public final class ToRead<T> {

    private static final int TICKS_IN_SECOND = 20;
    private static final int LONGEST_REST = 60 * TICKS_IN_SECOND;

    /** One look, which ends with {@link #succeeded}, {@link #failed}, or because of other settings. */
    public static final class Look<T> {

        private final Set<T> asked;
        private final int failures;

        private Look(@Nullable Set<T> asked, int failures) {
            this.asked = asked;
            this.failures = failures;
        }

        /** What to read, or null for everything. */
        public @Nullable Set<T> asked() {
            return this.asked;
        }
    }

    private final int looksAfterChange;
    private final int ticksBetweenCalls;
    /** What was named, and at how many looks it is still to be read. */
    private final Map<T, Integer> named = new HashMap<>();
    /** At how many looks everything is still to be read. */
    private int looksAtAll = 1;
    private int ticksSinceLook = TICKS_IN_SECOND;
    /** For how many of these nobody was free, because of that look. */
    private int ticksOfLook;
    private int ticksSinceAll;
    private int failures;
    private int rest;
    private int restLeft;

    /**
     * @param looksAfterChange more than one when the other plugin tells of a change before it makes it, as the first look may come too early
     * @param ticksBetweenCalls how often somebody calls {@link #next}
     */
    public ToRead(int looksAfterChange, int ticksBetweenCalls) {
        this.looksAfterChange = looksAfterChange;
        this.ticksBetweenCalls = ticksBetweenCalls;
    }

    public synchronized void change(@NotNull T one) {
        this.named.put(one, this.looksAfterChange);
    }

    /** For a change of which nobody knows what it is about. */
    public void changeAnything() {
        changeAnything(this.looksAfterChange);
    }

    /** @param looks for what takes the other plugin longer than usual */
    public synchronized void changeAnything(int looks) {
        this.looksAtAll = Math.max(this.looksAtAll, looks);
    }

    /** For what has changed already, such as settings. */
    public void readAll() {
        changeAnything(1);
    }

    /**
     * Call it in the same rhythm also while nobody can look. Null when there is nothing to do.
     *
     * @param isFree whether the last look has ended, with all that others do for it
     */
    public synchronized @Nullable Look<T> next(boolean isFree, int secondsBetweenAll) {
        this.ticksSinceLook += this.ticksBetweenCalls;
        this.ticksSinceAll += this.ticksBetweenCalls;
        this.ticksOfLook += isFree ? 0 : this.ticksBetweenCalls;
        if (this.restLeft > 0) {
            this.restLeft -= this.ticksBetweenCalls;
            if (this.restLeft <= 0) {
                this.looksAtAll = Math.max(this.looksAtAll, 1);
            }
        }
        boolean isAll = this.looksAtAll > 0 || this.ticksSinceAll >= secondsBetweenAll * TICKS_IN_SECOND;
        if (!isFree || this.ticksSinceLook < Math.max(TICKS_IN_SECOND, 2 * this.ticksOfLook) || !isAll && this.named.isEmpty()) {
            return null;
        }
        Set<T> asked = isAll ? null : new HashSet<>(this.named.keySet());
        this.named.replaceAll((any, looks) -> looks - 1);
        this.named.values().removeIf(looks -> looks == 0);
        this.ticksSinceLook = 0;
        this.ticksOfLook = 0;
        if (isAll) {
            this.looksAtAll = Math.max(0, this.looksAtAll - 1);
            this.ticksSinceAll = 0;
        }
        return new Look<>(asked, this.failures);
    }

    /** What it was to find is still unknown. */
    public synchronized void failed() {
        this.failures++;
        if (this.restLeft <= 0) {
            this.rest = Math.clamp(2L * this.rest, TICKS_IN_SECOND, LONGEST_REST);
            this.restLeft = this.rest;
        }
    }

    /** Everything that it found shows. */
    public synchronized void succeeded(@NotNull Look<T> look) {
        // Not when another one that began later has failed meanwhile
        if (look.asked == null && look.failures == this.failures) {
            this.rest = 0;
            this.restLeft = 0;
        }
    }
}
