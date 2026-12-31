package com.minecraftcitiesnetwork.prettymap.store;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * Packs 64 x 64 roofs and then as many heights of the ground, a byte each, so that each can still be looked up alone within some
 * billionths of a second. Hills take about a third of the room, a city a fifth, and places where all is the same two bytes.
 *
 * <p>In 8 x 8 spots heights differ by little, and in 4 x 4 by even less. So there is a head for each 8 x 8 spots, with the lowest of
 * them, and then for each quarter how much higher its lowest is, and for each spot how much higher it is than that, in as few bits as each needs, up to 7.
 * The roof and the ground of a spot always lie side by side, as whoever asks wants both. The few places where 7 bits are too little stay as they are.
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
    /** The most bits of a number, and how many bits say how many it has. */
    private static final int MOST = 7;
    private static final int WIDTH = 3;

    /**
     * What a head says, from its lowest bit on: the lowest roof and the lowest ground, then how many bits both numbers of a quarter take, then the same for the
     * spots of each quarter, the highest roof, and where all these numbers begin, in bytes from those of its row of heads.
     */
    private static final int GROUND = 8;
    private static final int WIDTHS = 2 * GROUND;
    private static final int QUARTERS = WIDTHS + 2 * WIDTH;
    private static final int HIGHEST = QUARTERS + 4 * 2 * WIDTH;
    private static final int START = HIGHEST + 8;

    private static final int ROWS = BLOCKS * BLOCKS * Long.BYTES;
    private static final int HEAD = ROWS + BLOCKS * Character.BYTES;
    /** Whoever reads several numbers at once reads eight bytes, also behind the last one. */
    private static final int TAIL = Long.BYTES;
    /** With 7 bits for each number. */
    private static final int LARGEST = HEAD + BLOCKS * BLOCKS * 2 * (QUARTER + BLOCK * BLOCK) + TAIL;
    /** So many bytes has what is the same all over, and what stays as it is. */
    private static final int SAME = 2;
    private static final int PLAIN = 2 * SPOTS;

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle CHARS = MethodHandles.byteArrayViewVarHandle(char[].class, ByteOrder.LITTLE_ENDIAN);

    /** Places with one roof and one ground all over, such as the sea. Large maps have many thousands, which share these. */
    private final byte[][] same = new byte[BYTE + 1][];
    private final byte[] room = new byte[LARGEST];
    /** How many bits are in the room. */
    private int size;
    /** The lowest and the highest of each quarter of 8 x 8 spots: roofs, and then ground. */
    private final int[] lowest = new int[8];
    private final int[] highest = new int[8];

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
            int corner = cornerOf(block);
            for (int k = 0; k < 8; k++) {
                measure(heights, corner + k / 4 * SPOTS, k);
            }
            int roof = lowestOf(this.lowest, 0);
            int ground = lowestOf(this.lowest, 4);
            int widths = widths(highestOf(this.lowest, 0) - roof, highestOf(this.lowest, 4) - ground);
            boolean isTooHigh = widths < 0;
            long head = roof | ground << GROUND | (long) widths << WIDTHS | (long) highestOf(this.highest, 0) << HIGHEST | (long) (start - row) << START;
            for (int k = 0; k < 4 && !isTooHigh; k++) {
                write(this.lowest[k] - roof, this.lowest[4 + k] - ground, widths);
            }
            for (int k = 0; k < 4 && !isTooHigh; k++) {
                int each = widths(this.highest[k] - this.lowest[k], this.highest[4 + k] - this.lowest[4 + k]);
                isTooHigh = each < 0;
                head |= (long) each << QUARTERS + k * 2 * WIDTH;
                for (int i = 0; i < QUARTER * QUARTER && each > 0; i++) {
                    int spot = corner + spotOf(k, i);
                    write((heights[spot] & BYTE) - this.lowest[k], (heights[SPOTS + spot] & BYTE) - this.lowest[4 + k], each);
                }
            }
            if (isTooHigh) {
                return heights.clone();
            }
            LONGS.set(this.room, block * Long.BYTES, head);
        }
        int size = Math.ceilDiv(this.size, Byte.SIZE) + TAIL;
        return size < PLAIN ? Arrays.copyOf(this.room, size) : heights.clone();
    }

    private static boolean isSame(byte @NotNull [] heights, int from) {
        return Arrays.mismatch(heights, from, from + SPOTS - 1, heights, from + 1, from + SPOTS) < 0;
    }

    private static int cornerOf(int block) {
        return block / BLOCKS * BLOCK * WIDE + block % BLOCKS * BLOCK;
    }

    /** Where a spot of a quarter lies, counted from the corner of its 8 x 8 spots. */
    private static int spotOf(int quarter, int i) {
        return ((quarter >> 1 & 1) * QUARTER + i / QUARTER) * WIDE + (quarter & 1) * QUARTER + i % QUARTER;
    }

    private void measure(byte @NotNull [] heights, int corner, int k) {
        int low = BYTE;
        int high = 0;
        for (int i = 0; i < QUARTER * QUARTER; i++) {
            int height = heights[corner + spotOf(k, i)] & BYTE;
            low = Math.min(low, height);
            high = Math.max(high, height);
        }
        this.lowest[k] = low;
        this.highest[k] = high;
    }

    private static int lowestOf(int @NotNull [] four, int from) {
        return Math.min(Math.min(four[from], four[from + 1]), Math.min(four[from + 2], four[from + 3]));
    }

    private static int highestOf(int @NotNull [] four, int from) {
        return Math.max(Math.max(four[from], four[from + 1]), Math.max(four[from + 2], four[from + 3]));
    }

    /** How many bits a roof and the ground need that are at most so high, 3 bits for each, or -1 when 7 are too few. */
    private static int widths(int roof, int ground) {
        int most = Math.max(roof, ground);
        return most >> MOST != 0 ? -1 : bitsFor(roof) | bitsFor(ground) << WIDTH;
    }

    private static int bitsFor(int most) {
        return Integer.SIZE - Integer.numberOfLeadingZeros(most);
    }

    private void write(int roof, int ground, int widths) {
        int at = this.size >> 3;
        int both = roof | ground << (widths & MOST);
        INTS.set(this.room, at, (int) INTS.get(this.room, at) | both << (this.size & 7));
        this.size += sum(widths);
    }

    /** All of these numbers together, of which each has 3 bits. There are at most eight. */
    private static int sum(int widths) {
        int pairs = (widths & 07070707) + (widths >> WIDTH & 07070707);
        return pairs * 01010101 >> 3 * 2 * WIDTH & 077;
    }

    /** The roof, and 256 times the ground. */
    static int bothAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == SAME) {
            return packed[0] & BYTE | (packed[1] & BYTE) << 8;
        }
        if (packed.length == PLAIN) {
            return packed[z * WIDE + x] & BYTE | (packed[SPOTS + z * WIDE + x] & BYTE) << 8;
        }
        long head = (long) LONGS.get(packed, (z / BLOCK * BLOCKS + x / BLOCK) * Long.BYTES);
        int start = start(packed, head, z / BLOCK);
        int quarter = z >> 1 & 2 | x >> 2 & 1;
        int widths = (int) (head >> WIDTHS) & 077;
        int quarters = (int) (head >> QUARTERS);
        int each = quarters >> quarter * 2 * WIDTH & 077;
        int before = quarters & (1 << quarter * 2 * WIDTH) - 1;
        int spot = z % QUARTER * QUARTER + x % QUARTER;
        return (int) head + read(packed, start + quarter * sum(widths), widths)
                + read(packed, start + 4 * sum(widths) + QUARTER * QUARTER * sum(before) + spot * sum(each), each) & 0xffff;
    }

    /** Where the numbers of 8 x 8 spots begin, in bits. */
    private static int start(byte @NotNull [] packed, long head, int row) {
        return ((char) CHARS.get(packed, ROWS + row * Character.BYTES) + (int) (head >>> START)) * Byte.SIZE;
    }

    /** Two numbers, the second one 256 times. */
    private static int read(byte @NotNull [] packed, int at, int widths) {
        return apart((int) INTS.get(packed, at >> 3) >>> (at & 7), widths);
    }

    private static int apart(int both, int widths) {
        int roof = widths & MOST;
        return both & (1 << roof) - 1 | (both >>> roof & (1 << (widths >> WIDTH)) - 1) << GROUND;
    }

    /** The highest roof of 8 x 8 spots. */
    static int highest(byte @NotNull [] packed, int block) {
        return switch (packed.length) {
            case SAME -> packed[0] & BYTE;
            case PLAIN -> spots(block).map(spot -> packed[spot] & BYTE).max().orElseThrow();
            default -> (int) ((long) LONGS.get(packed, block * Long.BYTES) >>> HIGHEST) & BYTE;
        };
    }

    /** The lowest ground of 8 x 8 spots. */
    static int lowest(byte @NotNull [] packed, int block) {
        return switch (packed.length) {
            case SAME -> packed[1] & BYTE;
            case PLAIN -> spots(block).map(spot -> packed[SPOTS + spot] & BYTE).min().orElseThrow();
            default -> (int) ((long) LONGS.get(packed, block * Long.BYTES) >>> GROUND) & BYTE;
        };
    }

    private static @NotNull IntStream spots(int block) {
        return IntStream.range(0, BLOCK * BLOCK).map(i -> cornerOf(block) + i / BLOCK * WIDE + i % BLOCK);
    }

    /** The other way round than {@link #pack}. */
    static void unpack(byte @NotNull [] packed, byte @NotNull [] into, int offset) {
        if (packed.length == SAME) {
            Arrays.fill(into, offset, offset + SPOTS, packed[0]);
            Arrays.fill(into, offset + SPOTS, offset + 2 * SPOTS, packed[1]);
            return;
        }
        if (packed.length == PLAIN) {
            System.arraycopy(packed, 0, into, offset, PLAIN);
            return;
        }
        for (int block = 0; block < BLOCKS * BLOCKS; block++) {
            int corner = offset + cornerOf(block);
            long head = (long) LONGS.get(packed, block * Long.BYTES);
            int widths = (int) (head >> WIDTHS) & 077;
            int start = start(packed, head, block / BLOCKS);
            int at = start + 4 * sum(widths);
            for (int k = 0; k < 4; k++) {
                int low = (int) head + read(packed, start + k * sum(widths), widths);
                int each = (int) (head >> QUARTERS + k * 2 * WIDTH) & 077;
                for (int row = 0; row < QUARTER; row++) {
                    unpackFour(packed, at, each, low, into, corner + spotOf(k, row * QUARTER));
                    at += QUARTER * sum(each);
                }
            }
        }
    }

    /** Four spots of a row take at most 56 bits, with at most 4 before them. */
    private static void unpackFour(byte @NotNull [] packed, int at, int widths, int low, byte @NotNull [] into, int to) {
        long numbers = (long) LONGS.get(packed, at >> 3) >>> (at & 7);
        for (int i = 0; i < QUARTER; i++) {
            int both = low + apart((int) numbers, widths);
            into[to + i] = (byte) both;
            into[SPOTS + to + i] = (byte) (both >> GROUND);
            numbers >>>= sum(widths);
        }
    }
}
