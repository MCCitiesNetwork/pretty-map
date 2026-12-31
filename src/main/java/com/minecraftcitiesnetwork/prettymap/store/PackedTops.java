package com.minecraftcitiesnetwork.prettymap.store;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Packs 64 x 64 roofs and then as many heights of the ground, a byte each, so that each can still be looked up alone within some
 * billionths of a second. Hills take about a third of the room, a city a fifth, and places where all is the same two bytes.
 *
 * <p>In 8 x 8 spots heights differ by little, and in 4 x 4 by even less. So there is a head for each 8 x 8 spots, with the lowest and the highest of
 * them, and then for each quarter how much higher its lowest is, and for each spot how much higher it is than that, in as few bits as each needs.
 */
final class PackedTops {

    /** Spots of a place to each side. */
    static final int WIDE = 64;
    static final int SPOTS = WIDE * WIDE;
    /** Heads to each side. */
    static final int BLOCKS = 8;
    private static final int BLOCK = WIDE / BLOCKS;
    private static final int QUARTER = BLOCK / 2;
    private static final int BYTE = 255;

    /**
     * What a head says of the roofs, from its lowest bit on: the lowest (8 bits), how many bits the lowest of a quarter takes and how many the spots of each quarter
     * (3 bits each), and the highest (8 bits).
     */
    private static final int WIDTH = 3;
    private static final int WIDTHS = 8;
    private static final int LAYER = WIDTHS + 5 * WIDTH;
    private static final int HIGHEST = LAYER;
    /** Then the same of the ground, but the highest, and where the numbers of these spots begin, in bytes from those of its row of heads. */
    private static final int GROUND = HIGHEST + 8;
    private static final int START = GROUND + LAYER;

    private static final int ROWS = BLOCKS * BLOCKS * Long.BYTES;
    private static final int HEAD = ROWS + BLOCKS * Character.BYTES;
    /** Whoever looks a number up reads two bytes, also behind the last one. */
    private static final int TAIL = Character.BYTES;
    /** With 8 bits for each number. */
    private static final int LARGEST = HEAD + BLOCKS * BLOCKS * 2 * (QUARTER + BLOCK * BLOCK) + TAIL;

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle CHARS = MethodHandles.byteArrayViewVarHandle(char[].class, ByteOrder.LITTLE_ENDIAN);

    /** Places with one roof and one ground all over, such as the sea. Large maps have many thousands, which share these. */
    private final byte[][] same = new byte[BYTE + 1][];
    private final byte[] room = new byte[LARGEST];
    /** How many bits are in the room. */
    private int size;

    /** One thread at a time. */
    byte @NotNull [] pack(byte @NotNull [] heights) {
        if (isSame(heights, 0) && isSame(heights, SPOTS)) {
            int roof = heights[0] & BYTE;
            if (this.same[roof] == null || this.same[roof][1] != heights[SPOTS]) {
                this.same[roof] = new byte[] {heights[0], heights[SPOTS]};
            }
            return this.same[roof];
        }
        Arrays.fill(this.room, (byte) 0);
        this.size = HEAD * Byte.SIZE;
        int row = 0;
        for (int block = 0; block < BLOCKS * BLOCKS; block++) {
            // Each begins with a byte of its own
            int start = Math.ceilDiv(this.size, Byte.SIZE);
            this.size = start * Byte.SIZE;
            if (block % BLOCKS == 0) {
                row = start;
                CHARS.set(this.room, ROWS + block / BLOCKS * Character.BYTES, (char) row);
            }
            int corner = block / BLOCKS * BLOCK * WIDE + block % BLOCKS * BLOCK;
            long head = add(heights, corner) | add(heights, SPOTS + corner) << GROUND | (long) (start - row) << START;
            int highest = 0;
            for (int i = 0; i < BLOCK * BLOCK; i++) {
                highest = Math.max(highest, heights[corner + i / BLOCK * WIDE + i % BLOCK] & BYTE);
            }
            LONGS.set(this.room, block * Long.BYTES, head | (long) highest << HIGHEST);
        }
        return Arrays.copyOf(this.room, Math.ceilDiv(this.size, Byte.SIZE) + TAIL);
    }

    private static boolean isSame(byte @NotNull [] heights, int from) {
        return Arrays.mismatch(heights, from, from + SPOTS - 1, heights, from + 1, from + SPOTS) < 0;
    }

    /** Adds the numbers of 8 x 8 spots, and returns their part of the head. */
    private long add(byte @NotNull [] heights, int corner) {
        int[] lowest = new int[4];
        int all = BYTE;
        int highestLow = 0;
        long head = 0;
        for (int k = 0; k < 4; k++) {
            int from = corner + (k >> 1) * QUARTER * WIDE + (k & 1) * QUARTER;
            int low = BYTE;
            int high = 0;
            for (int i = 0; i < QUARTER * QUARTER; i++) {
                int height = heights[from + i / QUARTER * WIDE + i % QUARTER] & BYTE;
                low = Math.min(low, height);
                high = Math.max(high, height);
            }
            lowest[k] = low;
            all = Math.min(all, low);
            highestLow = Math.max(highestLow, low);
            head |= (long) width(high - low) << WIDTHS + WIDTH + k * WIDTH;
        }
        int wide = width(highestLow - all);
        for (int low : lowest) {
            write(low - all, bits(wide));
        }
        for (int k = 0; k < 4; k++) {
            int from = corner + (k >> 1) * QUARTER * WIDE + (k & 1) * QUARTER;
            int bits = bits((int) (head >> WIDTHS + WIDTH + k * WIDTH));
            for (int i = 0; i < QUARTER * QUARTER && bits > 0; i++) {
                write((heights[from + i / QUARTER * WIDE + i % QUARTER] & BYTE) - lowest[k], bits);
            }
        }
        return head | (long) wide << WIDTHS | all;
    }

    /** How a head says how many bits a number needs: 7 stands for 8. */
    private static int width(int most) {
        return Math.min(7, Integer.SIZE - Integer.numberOfLeadingZeros(most));
    }

    private static int bits(int width) {
        int wide = width & 7;
        return wide == 7 ? 8 : wide;
    }

    private void write(int number, int bits) {
        int at = this.size >> 3;
        CHARS.set(this.room, at, (char) ((char) CHARS.get(this.room, at) | number << (this.size & 7)));
        this.size += bits;
    }

    private static int read(byte @NotNull [] packed, int at, int bits) {
        return (char) CHARS.get(packed, at >> 3) >> (at & 7) & (1 << bits) - 1;
    }

    private static long head(byte @NotNull [] packed, int x, int z) {
        return (long) LONGS.get(packed, (z / BLOCK * BLOCKS + x / BLOCK) * Long.BYTES);
    }

    /** Where the numbers of 8 x 8 spots begin, in bits. */
    private static int start(byte @NotNull [] packed, long head, int z) {
        return ((char) CHARS.get(packed, ROWS + z / BLOCK * Character.BYTES) + (int) (head >>> START)) * Byte.SIZE;
    }

    /** How many bits the numbers of one layer take. */
    private static int length(int layer) {
        int widths = layer >> WIDTHS + WIDTH;
        return 4 * bits(layer >> WIDTHS) + QUARTER * QUARTER * (bits(widths) + bits(widths >> WIDTH) + bits(widths >> 2 * WIDTH) + bits(widths >> 3 * WIDTH));
    }

    static int roofAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == 2) {
            return packed[0] & BYTE;
        }
        long head = head(packed, x, z);
        return at(packed, (int) head, start(packed, head, z), x, z);
    }

    static int groundAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == 2) {
            return packed[1] & BYTE;
        }
        long head = head(packed, x, z);
        return at(packed, (int) (head >>> GROUND), start(packed, head, z) + length((int) head), x, z);
    }

    /** @param start where the numbers of this layer begin, in bits */
    private static int at(byte @NotNull [] packed, int layer, int start, int x, int z) {
        int quarter = z / QUARTER % 2 * 2 + x / QUARTER % 2;
        int wide = bits(layer >> WIDTHS);
        int height = (layer & BYTE) + read(packed, start + quarter * wide, wide);
        int from = start + 4 * wide;
        int widths = layer >> WIDTHS + WIDTH;
        for (int k = 0; k < quarter; k++) {
            from += QUARTER * QUARTER * bits(widths);
            widths >>= WIDTH;
        }
        int bits = bits(widths);
        return height + read(packed, from + (z % QUARTER * QUARTER + x % QUARTER) * bits, bits);
    }

    /** The highest roof of 8 x 8 spots. */
    static int highest(byte @NotNull [] packed, int block) {
        return packed.length == 2 ? packed[0] & BYTE : (int) ((long) LONGS.get(packed, block * Long.BYTES) >>> HIGHEST) & BYTE;
    }

    /** The lowest ground of 8 x 8 spots. */
    static int lowest(byte @NotNull [] packed, int block) {
        return packed.length == 2 ? packed[1] & BYTE : (int) ((long) LONGS.get(packed, block * Long.BYTES) >>> GROUND) & BYTE;
    }

    /** The other way round than {@link #pack}. */
    static void unpack(byte @NotNull [] packed, byte @NotNull [] into, int offset) {
        if (packed.length == 2) {
            Arrays.fill(into, offset, offset + SPOTS, packed[0]);
            Arrays.fill(into, offset + SPOTS, offset + 2 * SPOTS, packed[1]);
            return;
        }
        for (int block = 0; block < BLOCKS * BLOCKS; block++) {
            int z = block / BLOCKS * BLOCK;
            int corner = offset + z * WIDE + block % BLOCKS * BLOCK;
            long head = (long) LONGS.get(packed, block * Long.BYTES);
            int start = start(packed, head, z);
            unpack(packed, (int) head, start, into, corner);
            unpack(packed, (int) (head >>> GROUND), start + length((int) head), into, corner + SPOTS);
        }
    }

    private static void unpack(byte @NotNull [] packed, int layer, int start, byte @NotNull [] into, int corner) {
        int wide = bits(layer >> WIDTHS);
        int from = start + 4 * wide;
        for (int k = 0; k < 4; k++) {
            int low = (layer & BYTE) + read(packed, start + k * wide, wide);
            int bits = bits(layer >> WIDTHS + WIDTH + k * WIDTH);
            int to = corner + (k >> 1) * QUARTER * WIDE + (k & 1) * QUARTER;
            for (int i = 0; i < QUARTER * QUARTER; i++) {
                into[to + i / QUARTER * WIDE + i % QUARTER] = (byte) (low + read(packed, from, bits));
                from += bits;
            }
        }
    }
}
