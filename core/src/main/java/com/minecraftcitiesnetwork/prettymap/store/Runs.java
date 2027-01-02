package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * The runs of one piece of level 0 to 2, and the plain way to write them, in which pieces are drawn. {@code docs/map-format.md} describes it.
 * {@link Dense} and {@link Guesser} write the same in fewer bytes. Keeps its memory, so use one per thread.
 */
final class Runs {

    static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    /** Where a piece has its number of kinds. The kinds follow. */
    private static final int TABLE = 4;
    /** No piece has as many layers. */
    static final int HIGHEST = 1 << 12;

    int lowest;
    int height;
    /** Where the runs of each column start, and where the last ones end. */
    final int[] starts = new int[COLUMNS + 1];
    char[] kinds = new char[1 << 14];
    char[] lengths = new char[1 << 14];

    /** Finds the number of a kind. */
    private final Numbers numbers = new Numbers();
    private int[] places = new int[1 << 12];

    static int number(byte @NotNull [] bytes, int at) {
        return bytes[at] & 255 | (bytes[at + 1] & 255) << 8;
    }

    void reserve(int runs) {
        if (this.kinds.length < runs) {
            this.kinds = Arrays.copyOf(this.kinds, Math.max(runs, this.kinds.length * 2));
            this.lengths = Arrays.copyOf(this.lengths, this.kinds.length);
        }
    }

    /** Returns where the runs end, or -1 when this is no piece. */
    int readPlain(byte @NotNull [] bytes, int from, int end) {
        int table = from + TABLE + 2;
        if (end < table) {
            return -1;
        }
        this.lowest = number(bytes, from);
        this.height = number(bytes, from + 2);
        int size = number(bytes, from + TABLE);
        int counts = table + 2 * size;
        int written = counts + 2 * COLUMNS;
        if (end < written || this.height >= HIGHEST) {
            return -1;
        }
        int all = 0;
        for (int i = 0; i < COLUMNS; i++) {
            this.starts[i] = all;
            all += one(bytes, counts, COLUMNS, i);
        }
        this.starts[COLUMNS] = all;
        int own = all - COLUMNS;
        int kinds = written + 2 * own;
        if (own < 0 || end < kinds + 2L * all) {
            return -1;
        }
        reserve(all);
        int next = 0;
        for (int column = 0; column < COLUMNS; column++) {
            int left = this.height;
            for (int run = this.starts[column]; run < this.starts[column + 1]; run++) {
                int kind = one(bytes, kinds, all, run);
                if (kind >= size) {
                    return -1;
                }
                this.kinds[run] = (char) one(bytes, table, size, kind);
                // The last run fills what is left of the column
                int length = run + 1 < this.starts[column + 1] ? one(bytes, written, own, next++) : left;
                this.lengths[run] = (char) length;
                left -= length;
            }
            if (left != 0) {
                return -1;
            }
        }
        return kinds + 2 * all;
    }

    /** One number of a list, which has first all low bytes and then all high bytes. */
    private static int one(byte @NotNull [] bytes, int list, int count, int i) {
        return bytes[list + i] & 255 | (bytes[list + count + i] & 255) << 8;
    }

    int mostPlain() {
        return TABLE + 2 + 2 * (COLUMNS + 3 * this.starts[COLUMNS]);
    }

    /** Kinds get their numbers in the order they are met, as {@code PieceWriter} does it. */
    int writePlain(byte @NotNull [] out, int from) {
        int all = this.starts[COLUMNS];
        this.numbers.clear();
        placesFor(all);
        for (int run = 0; run < all; run++) {
            this.places[run] = this.numbers.of(this.kinds[run]);
        }
        put(out, from, this.lowest);
        put(out, from + 2, this.height);
        int size = this.numbers.size();
        put(out, from + TABLE, size);
        int at = from + TABLE + 2;
        for (int i = 0; i < size; i++) {
            putOne(out, at, size, i, this.numbers.key(i));
        }
        at += 2 * size;
        for (int i = 0; i < COLUMNS; i++) {
            putOne(out, at, COLUMNS, i, this.starts[i + 1] - this.starts[i]);
        }
        at += 2 * COLUMNS;
        int own = all - COLUMNS;
        int next = 0;
        for (int column = 0; column < COLUMNS; column++) {
            for (int run = this.starts[column]; run < this.starts[column + 1] - 1; run++) {
                putOne(out, at, own, next++, this.lengths[run]);
            }
        }
        at += 2 * own;
        for (int run = 0; run < all; run++) {
            putOne(out, at, all, run, this.places[run]);
        }
        return at + 2 * all;
    }

    private void placesFor(int count) {
        if (this.places.length < count) {
            this.places = new int[count + count / 4];
        }
    }

    static void put(byte @NotNull [] out, int at, int number) {
        out[at] = (byte) number;
        out[at + 1] = (byte) (number >> 8);
    }

    private static void putOne(byte @NotNull [] out, int list, int count, int i, int number) {
        out[list + i] = (byte) number;
        out[list + count + i] = (byte) (number >> 8);
    }
}
