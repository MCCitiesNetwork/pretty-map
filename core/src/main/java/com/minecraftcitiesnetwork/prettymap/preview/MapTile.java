package com.minecraftcitiesnetwork.prettymap.preview;

import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Reads what the four pieces of a file wear on top: the map as it looks from straight above. Files of level 1 have a colour for
 * each block, after their cells, and those of level 8 to 11 have nothing else. docs/map-format.md describes them.
 */
final class MapTile {

    /** So many colours lie along each side. */
    static final int WIDE = 2 * Picture.WIDE;
    private static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    private static final int KINDS = 4;
    private static final int DENSE = 65535;
    private static final int BYTE = 256;
    /** From here on the mark of a column in a dense piece leaves out how much its floor differs. */
    private static final int FAR = 250;

    private final byte[] file;
    private int at;

    private MapTile(byte @NotNull [] file) {
        this.file = file;
    }

    /**
     * The colours from west to east and then north to south, as in a {@link Picture}. 0 is where there is nothing.
     *
     * @param file as it is when it is not packed
     * @param all  where they go
     */
    static void read(byte @NotNull [] file, int level, char @NotNull [] all) {
        Arrays.fill(all, (char) 0);
        new MapTile(file).read(level < Picture.FIRST, all);
    }

    private void read(boolean hasCells, char @NotNull [] all) {
        int from = 4 * Integer.BYTES;
        for (int i = 0; i < 4; i++) {
            int length = pair(i * Integer.BYTES) | pair(i * Integer.BYTES + 2) << 16;
            this.at = from;
            from += length;
            if (length > 0 && hasCells) {
                skipCells();
            }
            // Pieces from before version 0.1.2 end here
            if (this.at < from) {
                copy(all, ((i >> 1) * WIDE + (i & 1)) * Picture.WIDE);
            }
        }
    }

    private void copy(char @NotNull [] to, int corner) {
        int count = pair(this.at);
        int list = this.at + 2;
        int places = list + 2 * count;
        for (int i = 0; i < Picture.SIZE; i++) {
            int place = one(places + i) | (count > BYTE ? one(places + Picture.SIZE + i) << 8 : 0);
            to[corner + i / Picture.WIDE * WIDE + i % Picture.WIDE] = (char) (one(list + place) | one(list + count + place) << 8);
        }
    }

    private void skipCells() {
        int kinds = pair(this.at + KINDS);
        this.at += KINDS + 2;
        if (kinds == DENSE) {
            skipDense();
            return;
        }
        int counts = this.at + 2 * kinds;
        int runs = 0;
        for (int i = 0; i < COLUMNS; i++) {
            runs += one(counts + i) | one(counts + COLUMNS + i) << 8;
        }
        // How many runs, how long each is but for the last of a column, and their kinds
        this.at = counts + 2 * COLUMNS + 2 * (runs - COLUMNS) + 2 * runs;
    }

    private void skipDense() {
        int size = pair(this.at);
        this.at += 2;
        int direct = size <= BYTE ? size : BYTE - Math.ceilDiv(size - BYTE, BYTE - 1);
        for (int i = 0; i < 2 * size; i++) {
            number();
        }
        int marks = this.at;
        this.at += COLUMNS;
        for (int i = 0; i < COLUMNS; i++) {
            if (one(marks + i) >= FAR) {
                number();
            }
        }
        int used = number();
        int places = this.at;
        this.at += used;
        for (int i = 0; i < used; i++) {
            if (one(places + i) >= direct) {
                this.at++;
            }
        }
    }

    /** Seven bits per byte, the lowest first; the eighth says that more follow. */
    private int number() {
        int value = 0;
        int shift = 0;
        int next;
        do {
            next = one(this.at++);
            value |= (next & 127) << shift;
            shift += 7;
        } while (next > 127);
        return value;
    }

    private int one(int place) {
        return this.file[place] & 255;
    }

    private int pair(int place) {
        return one(place) | one(place + 1) << 8;
    }
}
