package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Writes pieces down column by column, as runs of equal cells. {@code docs/map-format.md} describes the result. Keeps
 * its memory between pieces, so use one per thread.
 */
final class PieceWriter {

    static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    private static final int HEAD = 6;

    /** One more than the place of each kind of cell in the list of kinds; 0 for those that are not in it. */
    private final char[] placeOf = new char[1 << 16];
    private final char[] runs = new char[COLUMNS];
    private char[] kinds = new char[256];
    private char[] lengths = new char[1 << 14];
    private char[] places = new char[1 << 14];
    private int kindCount;
    private int lengthCount;
    private int placeCount;
    private final Picture picture = new Picture();
    /** The pieces of one patch, one after the other. */
    private ByteBuffer out = ByteBuffer.allocate(1 << 20);

    /** From now on, the pieces written before are lost. */
    void startPatch() {
        this.out.clear();
    }

    /**
     * Cuts a piece out. Null when there is nothing in it.
     *
     * @param fromX  the column it starts at, which is one more than belongs to it
     * @param bottom the lowest layer there is
     * @param skin   the colours that the piece wears on top. Null: none
     */
    @Nullable ByteBuffer write(@NotNull Columns columns, int fromX, int fromZ, int bottom, char @Nullable [] skin) {
        int low = Columns.NOTHING;
        int high = -1;
        for (int i = 0; i < COLUMNS; i++) {
            int x = fromX + i % Piece.WIDE;
            int z = fromZ + i / Piece.WIDE;
            Columns.Tile tile = columns.tile(x, z);
            int column = Columns.Tile.column(x, z);
            int start = tile.starts()[column];
            char[] runs = tile.runs();
            int run = tile.starts()[column + 1] - 2;
            while (run >= start && !Columns.isSomething(runs[run])) {
                run -= 2;
            }
            if (run < start) {
                continue;
            }
            high = Math.max(high, runs[run + 1] - 1);
            run = start;
            while (!Columns.isSomething(runs[run])) {
                run += 2;
            }
            low = Math.min(low, run == start ? 0 : runs[run - 1]);
        }
        if (high < 0) {
            return null;
        }
        low = Math.max(bottom, low - 1);
        int layers = Math.min(PatchBuilder.TALLEST, high + 2) - low;
        this.kindCount = 0;
        this.lengthCount = 0;
        this.placeCount = 0;
        for (int i = 0; i < COLUMNS; i++) {
            int x = fromX + i % Piece.WIDE;
            int z = fromZ + i / Piece.WIDE;
            this.runs[i] = (char) cut(columns.tile(x, z), Columns.Tile.column(x, z), low, low + layers);
        }
        forgetKinds();
        ByteBuffer cells = finish(low, layers);
        if (skin == null) {
            return cells;
        }
        ByteBuffer worn = this.picture.write(skin);
        return ByteBuffer.allocate(cells.capacity() + worn.capacity()).put(cells).put(worn).flip();
    }

    /** The picture that a whole patch wears from afar. Null when there is nothing. */
    @Nullable ByteBuffer write(char @Nullable [] fromAfar) {
        return fromAfar == null ? null : this.picture.write(fromAfar);
    }

    /** Puts more bytes behind the piece that was written last. */
    @NotNull ByteBuffer append(@NotNull ByteBuffer piece, byte @NotNull [] more) {
        if (more.length == 0) {
            return piece;
        }
        if (this.out.remaining() < more.length) {
            return ByteBuffer.allocate(piece.capacity() + more.length).put(piece).put(more).flip();
        }
        this.out.put(more);
        return this.out.slice(piece.arrayOffset(), piece.capacity() + more.length);
    }

    private void forgetKinds() {
        for (int i = 0; i < this.kindCount; i++) {
            this.placeOf[this.kinds[i]] = 0;
        }
    }

    /** Makes room for so many bytes, and returns where they begin. */
    private int reserve(int size) {
        if (this.out.remaining() < size) {
            // Those written before keep the old memory for as long as they are needed
            this.out = ByteBuffer.allocate(Math.max(this.out.capacity() * 2, size));
        }
        return this.out.position();
    }

    /** Notes the runs of one column between two layers, and returns how many there are. */
    private int cut(@NotNull Columns.Tile tile, int column, int from, int to) {
        char[] runs = tile.runs();
        int end = tile.starts()[column + 1];
        int start = from;
        int count = 0;
        for (int run = tile.starts()[column]; run < end && start < to; run += 2) {
            if (runs[run + 1] > start) {
                count++;
                add(runs[run], Math.min(to, runs[run + 1]) - start, runs[run + 1] >= to);
                start = runs[run + 1];
            }
        }
        if (start < to) {
            count++;
            add((char) Looks.AIR, 0, true);
        }
        return count;
    }

    private void add(char kind, int length, boolean isLast) {
        if (this.placeCount == this.places.length) {
            this.places = Arrays.copyOf(this.places, this.placeCount * 2);
            this.lengths = Arrays.copyOf(this.lengths, this.placeCount * 2);
        }
        this.places[this.placeCount++] = (char) placeOf(kind);
        if (!isLast) {
            this.lengths[this.lengthCount++] = (char) length;
        }
    }

    private int placeOf(char kind) {
        if (this.placeOf[kind] == 0) {
            if (this.kindCount == this.kinds.length) {
                this.kinds = Arrays.copyOf(this.kinds, this.kindCount * 2);
            }
            this.kinds[this.kindCount++] = kind;
            this.placeOf[kind] = (char) this.kindCount;
        }
        return this.placeOf[kind] - 1;
    }

    private @NotNull ByteBuffer finish(int lowest, int layers) {
        int size = HEAD + 2 * (COLUMNS + this.kindCount + this.lengthCount + this.placeCount);
        int start = reserve(size);
        byte[] out = this.out.array();
        char[] head = {(char) lowest, (char) layers, (char) this.kindCount};
        for (int i = 0; i < head.length; i++) {
            out[start + 2 * i] = (byte) head[i];
            out[start + 2 * i + 1] = (byte) (head[i] >> 8);
        }
        int at = add(out, start + HEAD, this.kinds, this.kindCount);
        at = add(out, at, this.runs, COLUMNS);
        at = add(out, at, this.lengths, this.lengthCount);
        add(out, at, this.places, this.placeCount);
        this.out.position(start + size);
        return this.out.slice(start, size);
    }

    /** First all low bytes, then all high bytes: that packs better than pairs. */
    private static int add(byte @NotNull [] out, int at, char @NotNull [] numbers, int count) {
        for (int i = 0; i < count; i++) {
            out[at + i] = (byte) numbers[i];
            out[at + count + i] = (byte) (numbers[i] >> 8);
        }
        return at + 2 * count;
    }
}
