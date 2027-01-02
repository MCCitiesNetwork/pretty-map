package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A piece of level 3 to 6 as it lies in its file: a height and a colour for each spot, with one more row around it, and what floats above some of them. */
final class GroundPiece {

    static final int CELLS = Piece.CELLS;
    static final int WIDE = CELLS + 2;
    static final int SPOTS = WIDE * WIDE;
    /** Two bytes of the height, and three of the colour. */
    private static final int LISTS = 5;
    /** How many bytes tell of something that floats: its place, where it ends, where it begins, and its colour. */
    private static final int FLOATING = 9;

    /** Five lists, one after the other. */
    private final byte[] cells;
    /** What floats, in the order of the spots. Few pieces have any, but a large map has millions. */
    private char[] spots = {};
    private long[] floating = {};
    private int count;

    GroundPiece() {
        this(new byte[LISTS * SPOTS]);
    }

    private GroundPiece(byte @NotNull [] cells) {
        this.cells = cells;
    }

    /** The other way round than {@link #content}. */
    static @NotNull GroundPiece of(@NotNull ByteBuffer part) throws IOException {
        int size = LISTS * SPOTS;
        if (part.remaining() < size || (part.remaining() - size) % FLOATING != 0) {
            throw new IOException("A file of the map is broken");
        }
        byte[] cells = new byte[size];
        part.get(0, cells);
        GroundPiece piece = new GroundPiece(cells);
        piece.count = (part.remaining() - size) / FLOATING;
        piece.spots = new char[piece.count];
        piece.floating = new long[piece.count];
        for (int i = 0; i < piece.count; i++) {
            int[] numbers = new int[FLOATING];
            for (int k = 0; k < FLOATING; k++) {
                numbers[k] = part.get(size + k * piece.count + i) & 255;
            }
            piece.spots[i] = (char) (numbers[0] | numbers[1] << 8);
            piece.floating[i] = Floating.of(numbers[2] | numbers[3] << 8, numbers[4] | numbers[5] << 8, numbers[6] << 16 | numbers[7] << 8 | numbers[8]);
            if (piece.spots[i] >= SPOTS || i > 0 && piece.spots[i] <= piece.spots[i - 1]) {
                throw new IOException("A file of the map is broken");
            }
        }
        return piece;
    }

    /** What stands in the file, or null when there is only something in the row around the piece. It may be this piece itself, so nobody may change it. */
    @Nullable ByteBuffer content() {
        if (isEmpty()) {
            return null;
        }
        if (this.count == 0) {
            return ByteBuffer.wrap(this.cells);
        }
        byte[] all = Arrays.copyOf(this.cells, this.cells.length + this.count * FLOATING);
        for (int i = 0; i < this.count; i++) {
            long above = this.floating[i];
            int colour = Floating.colour(above);
            int[] numbers = {this.spots[i], this.spots[i] >> 8, Floating.top(above), Floating.top(above) >> 8, Floating.bottom(above),
                Floating.bottom(above) >> 8, colour >> 16, colour >> 8, colour};
            for (int k = 0; k < FLOATING; k++) {
                all[this.cells.length + k * this.count + i] = (byte) numbers[k];
            }
        }
        return ByteBuffer.wrap(all);
    }

    private boolean isEmpty() {
        for (int spot = 0; spot < SPOTS; spot++) {
            if (height(spot) != 0 && isInside(spot)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a spot belongs to the piece itself, and not to the row around it. */
    static boolean isInside(int spot) {
        return spot % WIDE > 0 && spot % WIDE <= CELLS && spot / WIDE > 0 && spot / WIDE <= CELLS;
    }

    /** 0 where there is nothing. */
    int height(int spot) {
        return this.cells[spot] & 255 | (this.cells[spot + SPOTS] & 255) << 8;
    }

    int colour(int spot) {
        return (this.cells[spot + 2 * SPOTS] & 255) << 16 | (this.cells[spot + 3 * SPOTS] & 255) << 8 | this.cells[spot + 4 * SPOTS] & 255;
    }

    /** As {@link Floating} packs it, or 0. */
    long floating(int spot) {
        int at = this.count == 0 ? -1 : Arrays.binarySearch(this.spots, 0, this.count, (char) spot);
        return at < 0 ? 0 : this.floating[at];
    }

    /** Returns whether the spot was different before. Without land there is no colour, and nothing floats. */
    boolean set(int spot, int height, int colour, long floating) {
        int shown = height == 0 ? 0 : colour & 0xffffff;
        long above = height == 0 ? 0 : floating;
        boolean isOther = false;
        if (height(spot) != height || colour(spot) != shown) {
            this.cells[spot] = (byte) height;
            this.cells[spot + SPOTS] = (byte) (height >> 8);
            this.cells[spot + 2 * SPOTS] = (byte) (shown >> 16);
            this.cells[spot + 3 * SPOTS] = (byte) (shown >> 8);
            this.cells[spot + 4 * SPOTS] = (byte) shown;
            isOther = true;
        }
        if (floating(spot) != above) {
            setFloating(spot, above);
            isOther = true;
        }
        return isOther;
    }

    private void setFloating(int spot, long above) {
        int at = Arrays.binarySearch(this.spots, 0, this.count, (char) spot);
        if (at >= 0 && above != 0) {
            this.floating[at] = above;
            return;
        }
        if (at >= 0) {
            this.count--;
            System.arraycopy(this.spots, at + 1, this.spots, at, this.count - at);
            System.arraycopy(this.floating, at + 1, this.floating, at, this.count - at);
            return;
        }
        if (this.count == this.spots.length) {
            int room = Math.min(SPOTS, this.count + this.count / 4 + 4);
            this.spots = Arrays.copyOf(this.spots, room);
            this.floating = Arrays.copyOf(this.floating, room);
        }
        int next = -at - 1;
        System.arraycopy(this.spots, next, this.spots, next + 1, this.count - next);
        System.arraycopy(this.floating, next, this.floating, next + 1, this.count - next);
        this.spots[next] = (char) spot;
        this.floating[next] = above;
        this.count++;
    }
}
