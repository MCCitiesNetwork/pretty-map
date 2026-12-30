package com.minecraftcitiesnetwork.prettymap.store;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Finds for each place of a file what it repeats: for every length the nearest earlier place that is the same for that long.
 * Gzip looks only for one long repeat. Keeps its memory, so use one per thread.
 */
final class Repeats {

    static final int SHORTEST = 3;
    static final int LONGEST = 258;
    /** A repeat is its distance times this, and its length. */
    static final int LENGTH_BITS = 9;
    static final int LENGTH = (1 << LENGTH_BITS) - 1;
    /** Gzip looks back so far. */
    private static final int WINDOW = 1 << 15;
    private static final int HASH_BITS = 15;
    private static final int MIX = 0x9e3779b1;
    /** It gives up after so many places, as in a file that says the same all the time. */
    private static final int TRIES = 500;
    private static final int NONE = -1;
    /** So many places are looked at in one step, which takes about 4 milliseconds. */
    private static final int AT_ONCE = 1 << 16;
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    /**
     * Trees of all places that begin with the same three bytes: what follows is less on one side and more on the other, and
     * later places stand above earlier ones.
     */
    private final int[] roots = new int[1 << HASH_BITS];
    private final int[] less = new int[WINDOW];
    private final int[] more = new int[WINDOW];
    private final int[] nearest = new int[LONGEST];

    /** Where the repeats of each place begin in the list. They end where those of the next begin. */
    private int[] starts = new int[0];
    /** The longest first. Shorter ones are nearer. */
    private int[] list = new int[1 << 16];
    private int size;
    /** How far it got. */
    private int next;

    int @NotNull [] starts() {
        return this.starts;
    }

    int @NotNull [] list() {
        return this.list;
    }

    /** Begins with another file. */
    void start(int length) {
        if (this.starts.length <= length) {
            this.starts = new int[length + length / 4 + 1];
        }
        Arrays.fill(this.roots, NONE);
        this.size = 0;
        this.next = 0;
    }

    /** Looks at some more places. Returns whether there are others left. */
    boolean goOn(byte @NotNull [] content, int length) {
        int end = Math.min(length, this.next + AT_ONCE);
        for (int i = this.next; i < end; i++) {
            this.starts[i] = this.size;
            if (length - i >= SHORTEST) {
                if (this.list.length < this.size + LONGEST) {
                    this.list = Arrays.copyOf(this.list, this.list.length * 2);
                }
                for (int found = findAt(content, i, Math.min(LONGEST, length - i)); found > 0; found--) {
                    this.list[this.size++] = this.nearest[found - 1];
                }
            }
        }
        this.starts[end] = this.size;
        this.next = end;
        return end < length;
    }

    /** Puts a place on top of its tree, and takes the tree apart on the way down. Returns how many repeats it met. */
    private int findAt(byte @NotNull [] content, int i, int most) {
        int hash = (content[i] << 16 ^ content[i + 1] << 8 ^ content[i + 2]) * MIX >>> Integer.SIZE - HASH_BITS;
        int other = this.roots[hash];
        this.roots[hash] = i;
        int oldest = Math.max(0, i - WINDOW + 1);
        int found = 0;
        int longest = SHORTEST - 1;
        // Where the next place with less and the next one with more belong, and how much those there have in common with this one
        int[] lessIn = this.less;
        int lessAt = i % WINDOW;
        int lessSame = 0;
        int[] moreIn = this.more;
        int moreAt = i % WINDOW;
        int moreSame = 0;
        for (int tries = 0; other >= oldest && tries < TRIES; tries++) {
            int same = same(content, other, i, Math.min(lessSame, moreSame), most);
            if (same > longest) {
                longest = same;
                this.nearest[found++] = i - other << LENGTH_BITS | same;
            }
            int at = other % WINDOW;
            if (same == most) {
                // This one takes its place
                lessIn[lessAt] = this.less[at];
                moreIn[moreAt] = this.more[at];
                return found;
            }
            if (content[other + same] < content[i + same]) {
                lessIn[lessAt] = other;
                lessIn = this.more;
                lessAt = at;
                lessSame = same;
            } else {
                moreIn[moreAt] = other;
                moreIn = this.less;
                moreAt = at;
                moreSame = same;
            }
            other = content[other + same] < content[i + same] ? this.more[at] : this.less[at];
        }
        lessIn[lessAt] = NONE;
        moreIn[moreAt] = NONE;
        return found;
    }

    /** How many bytes are the same at two places, when so many are known to be. */
    private static int same(byte @NotNull [] content, int one, int other, int known, int most) {
        int same = known;
        while (same + Long.BYTES <= most) {
            long different = (long) LONGS.get(content, one + same) ^ (long) LONGS.get(content, other + same);
            if (different != 0) {
                return same + Long.numberOfTrailingZeros(different) / Byte.SIZE;
            }
            same += Long.BYTES;
        }
        while (same < most && content[one + same] == content[other + same]) {
            same++;
        }
        return same;
    }
}
