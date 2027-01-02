package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Finds out where the bytes of a file change in kind, as from heights to colours. Gzip gives each part codes of its own,
 * and without help it does not notice where one begins. Keeps its memory, so use one per thread.
 */
final class Cuts {

    /** It looks at so many bytes at once, or at more when a file is large. */
    private static final int STEP = 512;
    private static final int MOST_STEPS = 1024;
    /** What another part costs, in bits. Measured on a city: with half or twice as much, files get larger. */
    private static final double PART = 1600;
    private static final int BYTES = 256;
    /** How many bits it takes to say one of so many, times that number. */
    private static final double[] BITS = new double[1 << 14];

    static {
        for (int i = 1; i < BITS.length; i++) {
            BITS[i] = workOut(i);
        }
    }

    /** How often each byte comes in a part, one part after the other. */
    private int[] counts = new int[0];
    private final int[] ends = new int[MOST_STEPS + 1];
    private final double[] costs = new double[MOST_STEPS + 1];
    /** What it saves to join a part and the next. */
    private final double[] gains = new double[MOST_STEPS + 1];
    /** The part after this one, as those that were joined are left out. */
    private final int[] next = new int[MOST_STEPS + 1];

    /** Returns where each part ends. The last one ends at the length. */
    int @NotNull [] find(byte @NotNull [] content, int length) {
        int step = Math.max(STEP, Math.ceilDiv(length, MOST_STEPS));
        int parts = Math.max(1, Math.ceilDiv(length, step));
        count(content, length, step, parts);
        int left = parts;
        for (int best = best(parts); best >= 0; best = best(parts)) {
            int joined = this.next[best];
            this.costs[best] += this.costs[joined] - this.gains[best] + PART;
            for (int i = 0; i < BYTES; i++) {
                this.counts[best * BYTES + i] += this.counts[joined * BYTES + i];
            }
            this.ends[best] = this.ends[joined];
            this.next[best] = this.next[joined];
            this.gains[best] = gain(best, parts);
            int before = best - 1;
            while (before >= 0 && this.next[before] != best) {
                before--;
            }
            if (before >= 0) {
                this.gains[before] = gain(before, parts);
            }
            // Nothing leads here any more
            this.gains[joined] = 0;
            this.next[joined] = -1;
            left--;
        }
        int[] found = new int[left];
        for (int i = 0, part = 0; i < left; i++, part = this.next[part]) {
            found[i] = this.ends[part];
        }
        return found;
    }

    private void count(byte @NotNull [] content, int length, int step, int parts) {
        if (this.counts.length < parts * BYTES) {
            this.counts = new int[parts * BYTES];
        }
        Arrays.fill(this.counts, 0, parts * BYTES, 0);
        for (int part = 0; part < parts; part++) {
            int from = part * step;
            this.ends[part] = Math.min(length, from + step);
            this.next[part] = part + 1;
            for (int i = from; i < this.ends[part]; i++) {
                this.counts[part * BYTES + (content[i] & 255)]++;
            }
            this.costs[part] = cost(part, part);
        }
        for (int part = 0; part < parts; part++) {
            this.gains[part] = gain(part, parts);
        }
    }

    /** The part that saves the most when it is joined with the next, or -1 when none does. */
    private int best(int parts) {
        int best = -1;
        double most = 0;
        for (int i = 0; i < parts; i++) {
            if (this.gains[i] > most) {
                most = this.gains[i];
                best = i;
            }
        }
        return best;
    }

    private double gain(int part, int parts) {
        int next = this.next[part];
        return next >= parts ? 0 : this.costs[part] + this.costs[next] + PART - cost(part, next);
    }

    /** How many bits the bytes of two parts take when they share their codes. The same part twice stands for itself. */
    private double cost(int one, int other) {
        double bits = 0;
        int all = 0;
        for (int i = 0; i < BYTES; i++) {
            int count = this.counts[one * BYTES + i] + (one == other ? 0 : this.counts[other * BYTES + i]);
            all += count;
            bits -= bits(count);
        }
        return bits + bits(all);
    }

    private static double bits(int count) {
        return count < BITS.length ? BITS[count] : workOut(count);
    }

    private static double workOut(int count) {
        return count * Math.log(count) / Math.log(2);
    }
}
