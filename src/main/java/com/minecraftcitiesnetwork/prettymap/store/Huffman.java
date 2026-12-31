package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Finds codes that are short for what comes often. Keeps its memory, so use one per thread. */
final class Huffman {

    /** No code of gzip is longer. */
    static final int LONGEST = 15;
    private static final int MOST = 320;
    private static final int PLACE_BITS = 10;
    private static final int PLACE = (1 << PLACE_BITS) - 1;

    private final long[] rare = new long[MOST];
    private long[] now = new long[2 * MOST];
    private long[] before = new long[2 * MOST];
    private final boolean[][] isPair = new boolean[LONGEST][2 * MOST];

    /**
     * Finds the lengths for which all takes the fewest bits when none may be longer than so many ("package-merge").
     *
     * @param counts how often each comes, from a place on
     * @param lengths gets the lengths, at the same places. 0 for what never comes
     */
    void lengths(int @NotNull [] counts, int from, int size, int longest, int @NotNull [] lengths) {
        Arrays.fill(lengths, from, from + size, 0);
        int used = 0;
        for (int i = from; i < from + size; i++) {
            if (counts[i] > 0) {
                this.rare[used++] = (long) counts[i] << PLACE_BITS | i;
            }
        }
        if (used <= 2) {
            for (int i = 0; i < used; i++) {
                lengths[(int) this.rare[i] & PLACE] = 1;
            }
            return;
        }
        Arrays.sort(this.rare, 0, used);
        int had = 0;
        for (int length = 0; length < longest; length++) {
            had = merge(used, had, this.isPair[length]);
        }
        int taken = 2 * used - 2;
        for (int length = longest - 1; length >= 0; length--) {
            int pairs = 0;
            for (int i = 0; i < taken; i++) {
                pairs += this.isPair[length][i] ? 1 : 0;
            }
            for (int i = 0; i < taken - pairs; i++) {
                lengths[(int) this.rare[i] & PLACE]++;
            }
            taken = 2 * pairs;
        }
    }

    /** Puts what comes into one list with the pairs of the list before, sorted by how often. Returns how long it is. */
    private int merge(int used, int had, boolean @NotNull [] isPair) {
        int size = 0;
        int pair = 0;
        for (int i = 0; i < used || pair + 1 < had; ) {
            long both = pair + 1 < had ? this.before[pair] + this.before[pair + 1] : Long.MAX_VALUE;
            isPair[size] = i == used || this.rare[i] >> PLACE_BITS > both;
            this.now[size] = isPair[size] ? both : this.rare[i++] >> PLACE_BITS;
            pair += isPair[size++] ? 2 : 0;
        }
        long[] swap = this.before;
        this.before = this.now;
        this.now = swap;
        return size;
    }

    /** Which bits stand for each, when only the lengths are known. The first bit is the lowest. */
    static int @NotNull [] codes(int @NotNull [] lengths, int from, int size) {
        int[] counts = new int[LONGEST + 1];
        for (int i = from; i < from + size; i++) {
            counts[lengths[i]]++;
        }
        counts[0] = 0;
        int[] next = new int[LONGEST + 1];
        for (int length = 1; length <= LONGEST; length++) {
            next[length] = next[length - 1] + counts[length - 1] << 1;
        }
        int[] codes = new int[size];
        for (int i = 0; i < size; i++) {
            int length = lengths[from + i];
            codes[i] = length == 0 ? 0 : Integer.reverse(next[length]++) >>> Integer.SIZE - length;
        }
        return codes;
    }
}
