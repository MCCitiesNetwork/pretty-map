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
 * <p>In 8 x 8 spots heights differ by little, and in 4 x 4 by even less. So there is a head for each 8 x 8 spots, with the lowest and the highest of
 * them, and then for each quarter how much higher its lowest is, and for each spot how much higher it is than that, in as few bits as each needs, up to 7.
 * The few places where that is too little stay as they are.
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
    private static final int MOST_BITS = 7;
    private static final int MOST = (1 << MOST_BITS) - 1;

    /**
     * What a head says of the roofs, from its lowest bit on: the lowest (8 bits), how many bits the lowest of a quarter takes and how many the spots of each quarter
     * (3 bits each), and the highest (8 bits).
     */
    private static final int WIDTH = 3;
    private static final int WIDTHS = 8;
    private static final int QUARTERS = WIDTHS + WIDTH;
    private static final int LAYER = WIDTHS + 5 * WIDTH;
    private static final int HIGHEST = LAYER;
    /** Then the same of the ground, but the highest, and where the numbers of these spots begin, in bytes from those of its row of heads. */
    private static final int GROUND = HIGHEST + 8;
    private static final int START = GROUND + LAYER;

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
            int corner = cornerOf(block);
            long roofs = add(heights, corner);
            long ground = add(heights, SPOTS + corner);
            if (roofs < 0 || ground < 0) {
                return heights.clone();
            }
            long head = roofs | ground << GROUND | (long) (start - row) << START;
            int highest = 0;
            for (int i = 0; i < BLOCK * BLOCK; i++) {
                highest = Math.max(highest, heights[corner + i / BLOCK * WIDE + i % BLOCK] & BYTE);
            }
            LONGS.set(this.room, block * Long.BYTES, head | (long) highest << HIGHEST);
        }
        int size = Math.ceilDiv(this.size, Byte.SIZE) + TAIL;
        return size < PLAIN ? Arrays.copyOf(this.room, size) : heights.clone();
    }

    private static boolean isSame(byte @NotNull [] heights, int from) {
        return Arrays.mismatch(heights, from, from + SPOTS - 1, heights, from + 1, from + SPOTS) < 0;
    }

    /** Adds the numbers of 8 x 8 spots, and returns their part of the head, or -1 when a number needs more than 7 bits. */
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
            if (high - low > MOST) {
                return -1;
            }
            lowest[k] = low;
            all = Math.min(all, low);
            highestLow = Math.max(highestLow, low);
            head |= (long) bitsFor(high - low) << QUARTERS + k * WIDTH;
        }
        if (highestLow - all > MOST) {
            return -1;
        }
        int wide = bitsFor(highestLow - all);
        for (int low : lowest) {
            write(low - all, wide);
        }
        for (int k = 0; k < 4; k++) {
            int from = corner + (k >> 1) * QUARTER * WIDE + (k & 1) * QUARTER;
            int bits = (int) (head >> QUARTERS + k * WIDTH) & MOST_BITS;
            for (int i = 0; i < QUARTER * QUARTER && bits > 0; i++) {
                write((heights[from + i / QUARTER * WIDE + i % QUARTER] & BYTE) - lowest[k], bits);
            }
        }
        return head | (long) wide << WIDTHS | all;
    }

    private static int bitsFor(int most) {
        return Integer.SIZE - Integer.numberOfLeadingZeros(most);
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

    /** How many bits a spot of each quarter takes, all together, for as many quarters as are in the number: 3 bits each. */
    private static int sum(int widths) {
        int pairs = (widths & 0707) + (widths >> WIDTH & 0707);
        return (pairs & 077) + (pairs >> 2 * WIDTH);
    }

    /** How many bits the numbers of one layer take. */
    private static int length(int layer) {
        return 4 * (layer >> WIDTHS & MOST_BITS) + QUARTER * QUARTER * sum(layer >> QUARTERS & 07777);
    }

    static int roofAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == SAME) {
            return packed[0] & BYTE;
        }
        if (packed.length == PLAIN) {
            return packed[z * WIDE + x] & BYTE;
        }
        long head = head(packed, x, z);
        return at(packed, (int) head, start(packed, head, z), x, z);
    }

    /** The roof, and 256 times the ground. */
    static int bothAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == SAME) {
            return packed[0] & BYTE | (packed[1] & BYTE) << 8;
        }
        if (packed.length == PLAIN) {
            return packed[z * WIDE + x] & BYTE | (packed[SPOTS + z * WIDE + x] & BYTE) << 8;
        }
        long head = head(packed, x, z);
        int start = start(packed, head, z);
        return at(packed, (int) head, start, x, z) | at(packed, (int) (head >>> GROUND), start + length((int) head), x, z) << 8;
    }

    /** @param start where the numbers of this layer begin, in bits */
    private static int at(byte @NotNull [] packed, int layer, int start, int x, int z) {
        int quarter = z >> 1 & 2 | x >> 2 & 1;
        int wide = layer >> WIDTHS & MOST_BITS;
        int widths = layer >> QUARTERS;
        int bits = widths >> quarter * WIDTH & MOST_BITS;
        int from = start + 4 * wide + QUARTER * QUARTER * sum(widths & (1 << quarter * WIDTH) - 1);
        return (layer & BYTE) + read(packed, start + quarter * wide, wide) + read(packed, from + (z % QUARTER * QUARTER + x % QUARTER) * bits, bits);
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

    private static int cornerOf(int block) {
        return block / BLOCKS * BLOCK * WIDE + block % BLOCKS * BLOCK;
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
            int start = start(packed, head, block / BLOCKS * BLOCK);
            unpack(packed, (int) head, start, into, corner);
            unpack(packed, (int) (head >>> GROUND), start + length((int) head), into, corner + SPOTS);
        }
    }

    private static void unpack(byte @NotNull [] packed, int layer, int start, byte @NotNull [] into, int corner) {
        int wide = layer >> WIDTHS & MOST_BITS;
        int from = start + 4 * wide;
        for (int k = 0; k < 4; k++) {
            int low = (layer & BYTE) + read(packed, start + k * wide, wide);
            int bits = layer >> QUARTERS + k * WIDTH & MOST_BITS;
            int to = corner + (k >> 1) * QUARTER * WIDE + (k & 1) * QUARTER;
            for (int half = 0; half < 2; half++) {
                // Eight numbers with up to 7 bits, and at most 4 bits before them
                long numbers = (long) LONGS.get(packed, from >> 3) >>> (from & 7);
                for (int i = 0; i < 2 * QUARTER; i++) {
                    into[to + i / QUARTER * WIDE + i % QUARTER] = (byte) (low + (numbers & (1 << bits) - 1));
                    numbers >>>= bits;
                }
                from += 2 * QUARTER * bits;
                to += 2 * WIDE;
            }
        }
    }
}
