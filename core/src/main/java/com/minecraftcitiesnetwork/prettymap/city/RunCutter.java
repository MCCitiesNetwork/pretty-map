package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Turns the columns of one tile after the other into runs of equal cells. Keeps its memory, so use one per thread. */
final class RunCutter {

    private static final char[] ALL_HIDDEN = new char[PatchBuilder.TALLEST];
    private static final char[] MANY_AIR = new char[32];

    static {
        Arrays.fill(ALL_HIDDEN, (char) Looks.HIDDEN);
    }

    private final int[] starts = new int[Columns.TILE_COLUMNS + 1];
    private char[] runs = new char[1 << 12];
    private int used;
    private int column;

    /** Begins with the first column of a tile. */
    void start() {
        this.used = 0;
        this.column = 0;
    }

    void endColumn() {
        this.starts[++this.column] = this.used;
    }

    /**
     * How many cells from there on are hidden. Most of a column is, from its bottom up, and this looks at many cells at once.
     */
    static int hidden(char @NotNull [] cells, int from, int end) {
        int length = Math.min(end - from, ALL_HIDDEN.length);
        int other = Arrays.mismatch(cells, from, from + length, ALL_HIDDEN, 0, length);
        return other < 0 ? length : other;
    }

    /** How many cells from there on are left without the air above them, which most of a column is as well. */
    static int withoutAir(char @NotNull [] cells, int from, int end) {
        int last = end;
        while (last - from >= MANY_AIR.length && Arrays.mismatch(cells, last - MANY_AIR.length, last, MANY_AIR, 0, MANY_AIR.length) < 0) {
            last -= MANY_AIR.length;
        }
        while (last > from && cells[last - 1] == Looks.AIR) {
            last--;
        }
        return last - from;
    }

    /** Writes the runs of a column down. */
    void cut(char @NotNull [] cells, int from, int height, int bottom) {
        int end = from + withoutAir(cells, from, from + height);
        if (bottom > 0 && end > from) {
            // Nobody asks what lies below, but runs have to start at the bottom
            add(Looks.HIDDEN, bottom);
        }
        int at = from + hidden(cells, from, end);
        if (at > from) {
            add(Looks.HIDDEN, bottom + at - from);
        }
        while (at < end) {
            char kind = cells[at++];
            while (at < end && cells[at] == kind) {
                at++;
            }
            add(kind, bottom + at - from);
        }
    }

    private void add(int kind, int end) {
        reserve(2);
        this.runs[this.used++] = (char) kind;
        this.runs[this.used++] = (char) end;
    }

    private void reserve(int more) {
        if (this.used + more > this.runs.length) {
            this.runs = Arrays.copyOf(this.runs, this.runs.length * 2 + more);
        }
    }

    /** Takes a column that is there already. */
    void copy(char @NotNull [] old, int from, int to) {
        reserve(to - from);
        System.arraycopy(old, from, this.runs, this.used, to - from);
        this.used += to - from;
    }

    /** Whether the column that was just cut is the same as another one. */
    boolean isSame(char @NotNull [] old, int from, int to) {
        return Arrays.equals(this.runs, this.starts[this.column], this.used, old, from, to);
    }

    /** The lowest layer of this column with something to see, or {@link Columns#NOTHING}. */
    int lowest() {
        int bottom = 0;
        for (int i = this.starts[this.column]; i < this.used; i += 2) {
            if (Columns.isSomething(this.runs[i])) {
                return bottom;
            }
            bottom = this.runs[i + 1];
        }
        return Columns.NOTHING;
    }

    /** Where the runs of each column start, and where the last ones end. */
    int @NotNull [] starts() {
        return this.starts.clone();
    }

    char @NotNull [] runs() {
        return Arrays.copyOf(this.runs, this.used);
    }
}
