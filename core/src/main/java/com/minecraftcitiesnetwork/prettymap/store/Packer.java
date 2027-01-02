package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;

/**
 * Packs and unpacks many files one after the other. It keeps its memory between them, as large arrays that come and go
 * keep the server's garbage collector busy. Use one per thread.
 */
final class Packer {

    /** What our files start with: packed, with no name and no date. */
    private static final byte[] HEAD = {0x1f, (byte) 0x8b, 8, 0, 0, 0, 0, 0, 0, (byte) 0xff};
    private static final int TAIL = 8;
    /** With less room than this, the end of a part may come out twice. */
    private static final int ROOM = 64;
    /** Where the head says how hard somebody tried, and what it says there: as quick as possible, or as small as Java can. */
    private static final int EFFORT = 8;
    private static final byte QUICK = 4;
    static final byte SMALL = 2;
    /** From {@link Squeezer}. No other program writes this number, and none looks at it. */
    static final byte SQUEEZED = 1;
    /** The same for a file that {@link Guesser} cannot make smaller either. */
    static final byte SMALLEST = 3;
    /** Nothing can be packed smaller than this many times, so a larger file is a broken one. */
    private static final int MOST_TIMES = 1100;

    private final Deflater small = new Deflater(Deflater.BEST_COMPRESSION, true);
    private final Deflater quick = new Deflater(Deflater.BEST_SPEED, true);
    private final Inflater inflater = new Inflater(true);
    private final Cuts cuts = new Cuts();
    private final CRC32 sum = new CRC32();
    private byte[] packed = new byte[1 << 16];
    /** For what comes after the end, where nothing should be. */
    private final byte[] beyond = new byte[1];

    /** Whether it was packed with this effort: {@link #SMALL} or {@link #SQUEEZED}. */
    static boolean isPacked(byte @NotNull [] zipped, byte effort) {
        return zipped.length > EFFORT && zipped[EFFORT] == effort;
    }

    /** Writes down that it was packed with this effort. */
    static void note(byte @NotNull [] zipped, byte effort) {
        zipped[EFFORT] = effort;
    }

    static byte @NotNull [] head(byte effort) {
        byte[] head = HEAD.clone();
        head[EFFORT] = effort;
        return head;
    }

    /**
     * @param content from its start up to its limit
     * @param isQuick takes a fraction of the time, and makes larger files
     */
    byte @NotNull [] zip(@NotNull ByteBuffer content, boolean isQuick) {
        Deflater deflater = isQuick ? this.quick : this.small;
        deflater.reset();
        System.arraycopy(HEAD, 0, this.packed, 0, HEAD.length);
        this.packed[EFFORT] = isQuick ? QUICK : SMALL;
        int size = HEAD.length;
        int from = 0;
        for (int end : isQuick ? new int[] {content.limit()} : this.cuts.find(content.array(), content.limit())) {
            deflater.setInput(content.array(), from, end - from);
            from = end;
            if (end == content.limit()) {
                deflater.finish();
            }
            int most;
            int more;
            do {
                if (this.packed.length - size < TAIL + ROOM) {
                    this.packed = Arrays.copyOf(this.packed, this.packed.length * 2);
                }
                most = this.packed.length - size - TAIL;
                more = deflater.deflate(this.packed, size, most, Deflater.SYNC_FLUSH);
                size += more;
            } while (more == most);
        }
        this.sum.reset();
        this.sum.update(content.array(), 0, content.limit());
        ByteBuffer.wrap(this.packed).order(ByteOrder.LITTLE_ENDIAN).putInt(size, (int) this.sum.getValue())
                .putInt(size + 4, content.limit());
        return Arrays.copyOf(this.packed, size + TAIL);
    }

    /** Unpacks into the same memory when there is room, and otherwise into new. The limit says where it ends. */
    @NotNull ByteBuffer unzip(byte @NotNull [] zipped, @NotNull ByteBuffer into) throws IOException {
        if (zipped.length < HEAD.length + TAIL || !Arrays.equals(zipped, 0, 4, HEAD, 0, 4)) {
            throw new IOException("A file of the map is broken");
        }
        ByteBuffer tail = ByteBuffer.wrap(zipped).order(ByteOrder.LITTLE_ENDIAN);
        int length = tail.getInt(zipped.length - 4);
        if (length < 0 || length > (long) zipped.length * MOST_TIMES) {
            throw new IOException("A file of the map is broken");
        }
        ByteBuffer out = room(into, length);
        this.inflater.reset();
        this.inflater.setInput(zipped, HEAD.length, zipped.length - HEAD.length - TAIL);
        try {
            int size = 0;
            for (int more = -1; size < length && more != 0; size += more) {
                more = this.inflater.inflate(out.array(), size, length - size);
            }
            this.sum.reset();
            this.sum.update(out.array(), 0, size);
            // Zeros at the end of a file, as a power cut leaves them, say that there is nothing in it, and that also fits the sum of nothing
            boolean isAll = this.inflater.inflate(this.beyond) == 0 && this.inflater.finished();
            if (size < length || !isAll || (int) this.sum.getValue() != tail.getInt(zipped.length - TAIL)) {
                throw new IOException("A file of the map is broken");
            }
        } catch (DataFormatException ex) {
            throw new IOException("A file of the map is broken", ex);
        }
        return out;
    }

    /** An array of at least that size, the same one if it is large enough, with its limit set. */
    static @NotNull ByteBuffer room(@NotNull ByteBuffer known, int size) {
        ByteBuffer room = known.capacity() >= size ? known : ByteBuffer.allocate(size + size / 4);
        return room.clear().limit(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    void close() {
        this.small.end();
        this.quick.end();
        this.inflater.end();
    }
}
