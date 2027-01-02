package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Packs files of level 0 to about two thirds of what gzip can, see {@link Guesses}, and gives them back byte for byte. All four pieces of a file become one
 * square of columns, as they repeat what lies at their edges. {@code docs/map-format.md} describes the file. Keeps its memory, so use one per
 * thread.
 */
final class Guesser {

    /** What such a file starts with. A gzip never does. */
    private static final byte[] MARK = {'L', 'M', 'G', '1'};
    private static final int SUM = MARK.length;
    /** The checksum counts from here on. */
    private static final int LENGTH = SUM + Integer.BYTES;
    private static final int PIECES = LENGTH + Integer.BYTES;
    /** Of each piece: its lowest layer, how many there are, and the length of what comes after its runs. */
    private static final int ABOUT = 6;
    private static final int HEAD = PIECES + 4 * ABOUT;
    private static final int PLAIN_HEAD = 4 * Integer.BYTES;
    private static final int MOST = 65535;
    private static final int HIDDEN = 65535;
    /** Columns of a piece without those that repeat what its neighbours hold. */
    private static final int OWN = Piece.WIDE - 2;

    private final Guesses guesses = new Guesses();
    private final Runs piece = new Runs();
    private final CRC32 sum = new CRC32();
    private byte[] room = new byte[1 << 16];
    private ByteBuffer again = ByteBuffer.allocate(0);

    /** Where the runs of each place begin and end in the lists below, before those that are alike share theirs. */
    private final int[] froms = new int[Guesses.PLACES];
    private final int[] tos = new int[Guesses.PLACES];
    private char[] kinds = new char[1 << 15];
    private char[] ends = new char[1 << 15];
    private int used;

    static boolean isGuessed(byte @NotNull [] file) {
        return file.length >= HEAD && Arrays.equals(file, 0, MARK.length, MARK, 0, MARK.length);
    }

    /** Packs a file whose pieces are all plain. Null when it would not come back as it is. */
    byte @Nullable [] pack(@NotNull ByteBuffer plain) throws IOException {
        byte[] bytes = plain.array();
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer head = ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN).put(MARK);
        int lowest = Integer.MAX_VALUE;
        int highest = 0;
        int rests = 0;
        for (int i = 0, from = PLAIN_HEAD; i < 4; i++) {
            int end = from + in.getInt(i * Integer.BYTES);
            int rest = end > from ? this.piece.readPlain(bytes, from, end) : end;
            if (rest < 0 || end - rest > MOST || end > from && this.piece.height == 0) {
                return null;
            }
            if (end > from) {
                head.putShort(PIECES + i * ABOUT, (short) this.piece.lowest).putShort(PIECES + i * ABOUT + 2, (short) this.piece.height)
                        .putShort(PIECES + i * ABOUT + 4, (short) (end - rest));
                lowest = Math.min(lowest, this.piece.lowest);
                highest = Math.max(highest, this.piece.lowest + this.piece.height);
                rests += end - rest;
            }
            from = end;
        }
        int height = highest - lowest;
        if (height <= 0 || height >= Runs.HIGHEST) {
            return null;
        }
        takeColumns(plain, lowest, height);
        share();
        this.guesses.write(this.room, HEAD, height);
        for (int z = 0; z < Guesses.WIDE; z++) {
            this.guesses.row(z);
        }
        int end = this.guesses.finish();
        byte[] file = Arrays.copyOf(this.guesses.bytes(), end + rests);
        this.room = this.guesses.bytes();
        head.putInt(LENGTH, end - HEAD).get(0, file, 0, HEAD);
        for (int i = 0, from = PLAIN_HEAD, to = end; i < 4; i++) {
            from += in.getInt(i * Integer.BYTES);
            int rest = head.getShort(PIECES + i * ABOUT + 4) & MOST;
            System.arraycopy(bytes, from - rest, file, to, rest);
            to += rest;
        }
        ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).putInt(SUM, sumOf(file));
        this.again = unpack(file, this.again);
        return this.again.equals(plain) ? file : null;
    }

    private int sumOf(byte @NotNull [] file) {
        this.sum.reset();
        this.sum.update(file, LENGTH, file.length - LENGTH);
        return (int) this.sum.getValue();
    }

    /** Puts the runs of all four pieces into one square, each counted from its lowest layer. */
    private void takeColumns(@NotNull ByteBuffer plain, int lowest, int height) {
        this.used = 0;
        Arrays.fill(this.tos, 0);
        ByteBuffer in = ByteBuffer.wrap(plain.array()).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0, from = PLAIN_HEAD; i < 4; i++) {
            int end = from + in.getInt(i * Integer.BYTES);
            if (end > from) {
                this.piece.readPlain(plain.array(), from, end);
                for (int column = 0; column < Runs.COLUMNS; column++) {
                    int x = column % Piece.WIDE;
                    int z = column / Piece.WIDE;
                    int place = placeOf(i, column);
                    if (this.tos[place] == 0 || x > 0 && x <= OWN && z > 0 && z <= OWN) {
                        takeColumn(column, place, this.piece.lowest - lowest, height);
                    }
                }
            }
            from = end;
        }
        for (int place = 0; place < Guesses.PLACES; place++) {
            if (this.tos[place] == 0) {
                // Nobody knows what is there, and nobody asks
                this.froms[place] = this.used;
                add(0, height, this.used);
                this.tos[place] = this.used;
            }
        }
    }

    private static int placeOf(int piece, int column) {
        return ((piece >> 1) * OWN + column / Piece.WIDE) * Guesses.WIDE + (piece & 1) * OWN + column % Piece.WIDE;
    }

    private void takeColumn(int column, int place, int down, int height) {
        int first = this.used;
        this.froms[place] = first;
        if (down > 0) {
            add(HIDDEN, down, first);
        }
        int y = down;
        for (int run = this.piece.starts[column]; run < this.piece.starts[column + 1]; run++) {
            y += this.piece.lengths[run];
            add(this.piece.kinds[run], y, first);
        }
        if (y < height) {
            add(0, height, first);
        }
        this.tos[place] = this.used;
    }

    /** Adds a run to the column that began there, or makes its last one longer. */
    private void add(int kind, int end, int first) {
        if (this.used > first && this.kinds[this.used - 1] == kind) {
            this.ends[this.used - 1] = (char) end;
            return;
        }
        if (this.used == this.kinds.length) {
            this.kinds = Arrays.copyOf(this.kinds, 2 * this.used);
            this.ends = Arrays.copyOf(this.ends, 2 * this.used);
        }
        this.kinds[this.used] = (char) kind;
        this.ends[this.used++] = (char) end;
    }

    /** Gives columns that are alike the same number, but only when they lie side by side, as nobody looks further. */
    private void share() {
        Guesses all = this.guesses;
        int made = 0;
        all.starts[1] = 0;
        for (int place = 0; place < Guesses.PLACES; place++) {
            int x = place % Guesses.WIDE;
            boolean hasNorth = place >= Guesses.WIDE;
            int id = 0;
            if (x > 0 && isSame(place, place - 1)) {
                id = all.ids[place - 1];
            } else if (hasNorth && isSame(place, place - Guesses.WIDE)) {
                id = all.ids[place - Guesses.WIDE];
            } else if (hasNorth && x < Guesses.WIDE - 1 && isSame(place, place - Guesses.WIDE + 1)) {
                id = all.ids[place - Guesses.WIDE + 1];
            } else if (hasNorth && x > 0 && isSame(place, place - Guesses.WIDE - 1)) {
                id = all.ids[place - Guesses.WIDE - 1];
            }
            if (id == 0) {
                id = ++made;
                int count = this.tos[place] - this.froms[place];
                int to = all.starts[id];
                all.reserve(to + count);
                System.arraycopy(this.kinds, this.froms[place], all.kinds, to, count);
                System.arraycopy(this.ends, this.froms[place], all.ends, to, count);
                all.starts[id + 1] = to + count;
            }
            all.ids[place] = id;
        }
    }

    private boolean isSame(int one, int other) {
        return Arrays.equals(this.kinds, this.froms[one], this.tos[one], this.kinds, this.froms[other], this.tos[other])
                && Arrays.equals(this.ends, this.froms[one], this.tos[one], this.ends, this.froms[other], this.tos[other]);
    }

    /** Gives a file back with all pieces plain, in the same memory when there is room. */
    @NotNull ByteBuffer unpack(byte @NotNull [] file, @NotNull ByteBuffer into) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (!isGuessed(file) || in.getInt(SUM) != sumOf(file)) {
            throw new IOException("A file of the map is broken");
        }
        int lowest = Integer.MAX_VALUE;
        int highest = 0;
        for (int i = 0; i < 4; i++) {
            int height = in.getShort(PIECES + i * ABOUT + 2) & MOST;
            if (height > 0) {
                int low = in.getShort(PIECES + i * ABOUT) & MOST;
                lowest = Math.min(lowest, low);
                highest = Math.max(highest, low + height);
            }
        }
        this.guesses.read(file, HEAD, highest - lowest);
        for (int z = 0; z < Guesses.WIDE; z++) {
            this.guesses.row(z);
        }
        int rest = HEAD + in.getInt(LENGTH);
        int to = PLAIN_HEAD;
        ByteBuffer out = Packer.room(into, PLAIN_HEAD);
        for (int i = 0; i < 4; i++) {
            int start = to;
            int height = in.getShort(PIECES + i * ABOUT + 2) & MOST;
            int more = in.getShort(PIECES + i * ABOUT + 4) & MOST;
            if (height > 0) {
                cut(i, in.getShort(PIECES + i * ABOUT) & MOST, height, lowest);
                ByteBuffer larger = Packer.room(out, to + this.piece.mostPlain() + more);
                if (larger.array() != out.array()) {
                    System.arraycopy(out.array(), 0, larger.array(), 0, to);
                    out = larger;
                }
                to = this.piece.writePlain(out.array(), to);
                System.arraycopy(file, rest, out.array(), to, more);
                to += more;
                rest += more;
            }
            out.putInt(i * Integer.BYTES, to - start);
        }
        return out.limit(to);
    }

    /** Takes the runs of one piece out of the square. */
    private void cut(int i, int low, int height, int lowest) {
        Guesses all = this.guesses;
        this.piece.lowest = low;
        this.piece.height = height;
        int down = low - lowest;
        int used = 0;
        for (int column = 0; column < Runs.COLUMNS; column++) {
            this.piece.starts[column] = used;
            int run = all.starts[all.ids[placeOf(i, column)]];
            while (all.ends[run] <= down) {
                run++;
            }
            this.piece.reserve(used + height);
            for (int y = down; y < down + height; run++) {
                int end = Math.min(all.ends[run], down + height);
                this.piece.kinds[used] = all.kinds[run];
                this.piece.lengths[used++] = (char) (end - y);
                y = end;
            }
        }
        this.piece.starts[Runs.COLUMNS] = used;
    }
}
