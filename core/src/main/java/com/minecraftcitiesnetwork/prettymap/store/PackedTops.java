package com.minecraftcitiesnetwork.prettymap.store;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Packs 64 x 64 roofs and then as many heights of the ground, a byte each, so that each can still be looked up alone within some
 * billionths of a second. Hills take about a third of the room, and places where all is the same two bytes.
 *
 * <p>In 4 x 4 spots heights differ by little. So there is a head for each such block, with its lowest roof and its lowest ground, and then for each spot how much higher
 * both are, in as few bits as the block needs, up to 7. Roof and ground lie side by side, as whoever asks wants both. The few places where 7 bits are too little stay as they are.
 */
final class PackedTops {

    /** Spots of a place to each side. */
    static final int WIDE = 64;
    static final int SPOTS = WIDE * WIDE;
    private static final int BLOCK = 4;
    /** Blocks of a place to each side. */
    private static final int BLOCKS = WIDE / BLOCK;
    private static final int BYTE = 255;
    /** The most bits of a number, and how many bits say how many it has. */
    private static final int MOST = 7;
    private static final int WIDTH = 3;

    /**
     * What a head says, from its lowest bit on: the lowest roof, the lowest ground, how many bits a roof takes and how many the ground, and where the
     * numbers of the block begin, in bytes from those of its row of blocks.
     */
    private static final int GROUND = 8;
    private static final int WIDTHS = 2 * GROUND;
    private static final int START = WIDTHS + 2 * WIDTH;

    private static final int ROWS = BLOCKS * BLOCKS * Integer.BYTES;
    private static final int HEAD = ROWS + BLOCKS * Character.BYTES;
    /** Whoever reads several numbers at once reads eight bytes, also behind the last one. */
    private static final int TAIL = Long.BYTES;
    /** With 7 bits for each number. */
    private static final int LARGEST = HEAD + 2 * SPOTS * MOST / Byte.SIZE + TAIL;
    /** So many bytes has what is the same all over, and what stays as it is. */
    private static final int SAME = 2;
    private static final int PLAIN = 2 * SPOTS;

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle CHARS = MethodHandles.byteArrayViewVarHandle(char[].class, ByteOrder.LITTLE_ENDIAN);

    /** Places with one roof and one ground all over, such as the sea. Large maps have many thousands, which share these. */
    private final byte[][] same = new byte[BYTE + 1][];
    private final byte[] room = new byte[LARGEST];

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
        int size = HEAD;
        int row = 0;
        for (int block = 0; block < BLOCKS * BLOCKS; block++) {
            if (block % BLOCKS == 0) {
                row = size;
                CHARS.set(this.room, ROWS + block / BLOCKS * Character.BYTES, (char) row);
            }
            int corner = block / BLOCKS * BLOCK * WIDE + block % BLOCKS * BLOCK;
            int roof = BYTE;
            int highestRoof = 0;
            int ground = BYTE;
            int highestGround = 0;
            for (int i = 0; i < BLOCK * BLOCK; i++) {
                int spot = corner + i / BLOCK * WIDE + i % BLOCK;
                roof = Math.min(roof, heights[spot] & BYTE);
                highestRoof = Math.max(highestRoof, heights[spot] & BYTE);
                ground = Math.min(ground, heights[SPOTS + spot] & BYTE);
                highestGround = Math.max(highestGround, heights[SPOTS + spot] & BYTE);
            }
            int roofBits = bitsFor(highestRoof - roof);
            int groundBits = bitsFor(highestGround - ground);
            if (roofBits > MOST || groundBits > MOST) {
                return heights.clone();
            }
            INTS.set(this.room, block * Integer.BYTES, roof | ground << GROUND | (roofBits | groundBits << WIDTH) << WIDTHS | size - row << START);
            for (int i = 0; i < BLOCK * BLOCK; i++) {
                int spot = corner + i / BLOCK * WIDE + i % BLOCK;
                int both = (heights[spot] & BYTE) - roof | (heights[SPOTS + spot] & BYTE) - ground << roofBits;
                int at = i * (roofBits + groundBits);
                INTS.set(this.room, size + (at >> 3), (int) INTS.get(this.room, size + (at >> 3)) | both << (at & 7));
            }
            size += BLOCK * BLOCK * (roofBits + groundBits) / Byte.SIZE;
        }
        return size + TAIL < PLAIN ? Arrays.copyOf(this.room, size + TAIL) : heights.clone();
    }

    private static boolean isSame(byte @NotNull [] heights, int from) {
        return Arrays.mismatch(heights, from, from + SPOTS - 1, heights, from + 1, from + SPOTS) < 0;
    }

    private static int bitsFor(int most) {
        return Integer.SIZE - Integer.numberOfLeadingZeros(most);
    }

    /** The roof, and 256 times the ground. */
    static int bothAt(byte @NotNull [] packed, int x, int z) {
        if (packed.length == SAME) {
            return packed[0] & BYTE | (packed[1] & BYTE) << GROUND;
        }
        if (packed.length == PLAIN) {
            return packed[z * WIDE + x] & BYTE | (packed[SPOTS + z * WIDE + x] & BYTE) << GROUND;
        }
        int head = (int) INTS.get(packed, (z / BLOCK * BLOCKS + x / BLOCK) * Integer.BYTES);
        int at = (z % BLOCK * BLOCK + x % BLOCK) * bitsOf(head);
        return add(head, (int) INTS.get(packed, start(packed, head, z / BLOCK) + (at >> 3)) >>> (at & 7));
    }

    /** Where the numbers of a block begin, in bytes. */
    private static int start(byte @NotNull [] packed, int head, int row) {
        return (char) CHARS.get(packed, ROWS + row * Character.BYTES) + (head >>> START);
    }

    /** How many bits a spot takes, for both numbers. */
    private static int bitsOf(int head) {
        return (head >> WIDTHS & MOST) + (head >> WIDTHS + WIDTH & MOST);
    }

    /** Both heights of a spot, from the lowest in its block and the numbers of the spot. */
    private static int add(int head, int numbers) {
        int roofBits = head >> WIDTHS & MOST;
        int groundBits = head >> WIDTHS + WIDTH & MOST;
        return (head & 0xffff) + (numbers & (1 << roofBits) - 1) + ((numbers >>> roofBits & (1 << groundBits) - 1) << GROUND);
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
            int head = (int) INTS.get(packed, block * Integer.BYTES);
            int start = start(packed, head, block / BLOCKS);
            int bits = bitsOf(head);
            for (int row = 0; row < BLOCK; row++) {
                int to = offset + (block / BLOCKS * BLOCK + row) * WIDE + block % BLOCKS * BLOCK;
                // Four spots take at most 56 bits, with at most 4 before them
                int at = row * BLOCK * bits;
                long numbers = (long) LONGS.get(packed, start + (at >> 3)) >>> (at & 7);
                for (int i = 0; i < BLOCK; i++) {
                    int both = add(head, (int) numbers);
                    into[to + i] = (byte) both;
                    into[SPOTS + to + i] = (byte) (both >> GROUND);
                    numbers >>>= bits;
                }
            }
        }
    }
}
