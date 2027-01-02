package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import java.util.function.IntPredicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A square of columns of cells, each kept as runs of equal cells from the bottom up. It takes a tenth of the room that
 * the cells themselves would. Above its last run a column is air.
 */
final class Columns {

    /** Columns along each side of a tile, which is the part that is written anew when something in it changes. */
    static final int TILE = 16;
    static final int TILE_COLUMNS = TILE * TILE;
    static final int NOTHING = Integer.MAX_VALUE;

    /**
     * @param starts where the runs of each column start, and where the last ones end
     * @param runs   for each run its kind and the layer above it
     * @param lowest the lowest layer with something to see, or {@link #NOTHING}
     */
    record Tile(int @NotNull [] starts, char @NotNull [] runs, int lowest) {

        /** The place of a column in {@link #starts}. */
        static int column(int x, int z) {
            return z % TILE * TILE + x % TILE;
        }
    }

    private static final Tile EMPTY = new Tile(new int[TILE_COLUMNS + 1], new char[0], NOTHING);

    private final int wide;
    private final Tile[] tiles;

    /** @param wide how many columns wide and deep it is, a multiple of {@link #TILE} */
    Columns(int wide) {
        this.wide = wide;
        this.tiles = new Tile[wide / TILE * (wide / TILE)];
        Arrays.fill(this.tiles, EMPTY);
    }

    @NotNull Tile tile(int x, int z) {
        return this.tiles[z / TILE * (this.wide / TILE) + x / TILE];
    }

    /** Cells of a box that lie column by column, each from the bottom up, starting at some layer. */
    record Cells(char @NotNull [] cells, @NotNull Box box, int height, int bottom) {

        int column(int x, int z) {
            return ((z - this.box.z()) * this.box.wide() + x - this.box.x()) * this.height;
        }
    }

    /**
     * Takes over all columns in a part of the cells. Returns the box around those that are different now, or null.
     *
     * @param cutter memory to work in
     */
    @Nullable Box take(@NotNull Cells from, @NotNull Box part, @NotNull RunCutter cutter) {
        Bounds changed = new Bounds();
        for (int z = part.z() / TILE; z * TILE < part.endZ(); z++) {
            for (int x = part.x() / TILE; x * TILE < part.endX(); x++) {
                takeTile(from, x * TILE, z * TILE, part, cutter, changed);
            }
        }
        return changed.isEmpty() ? null : changed.box();
    }

    private void takeTile(@NotNull Cells from, int tileX, int tileZ, @NotNull Box part, @NotNull RunCutter cutter,
                          @NotNull Bounds changed) {
        int number = tileZ / TILE * (this.wide / TILE) + tileX / TILE;
        Tile old = this.tiles[number];
        cutter.start();
        int lowest = NOTHING;
        boolean isOther = false;
        for (int i = 0; i < TILE_COLUMNS; i++) {
            int x = tileX + i % TILE;
            int z = tileZ + i / TILE;
            if (x >= part.x() && x < part.endX() && z >= part.z() && z < part.endZ()) {
                cutter.cut(from.cells, from.column(x, z), from.height, from.bottom);
                if (!cutter.isSame(old.runs, old.starts[i], old.starts[i + 1])) {
                    isOther = true;
                    changed.add(x, z);
                }
            } else {
                cutter.copy(old.runs, old.starts[i], old.starts[i + 1]);
            }
            lowest = Math.min(lowest, cutter.lowest());
            cutter.endColumn();
        }
        if (isOther) {
            this.tiles[number] = new Tile(cutter.starts(), cutter.runs(), lowest);
        }
    }

    /** Writes the cells of a box out again. Its lowest layer is 0. */
    void unpack(@NotNull Cells into) {
        Box box = into.box;
        for (int i = 0; i < box.columns(); i++) {
            int x = box.x() + i % box.wide();
            int z = box.z() + i / box.wide();
            Tile tile = tile(x, z);
            int column = Tile.column(x, z);
            int from = i * into.height;
            int end = from + into.height;
            int at = from;
            for (int run = tile.starts[column]; run < tile.starts[column + 1]; run += 2) {
                Arrays.fill(into.cells, at, from + tile.runs[run + 1], tile.runs[run]);
                at = from + tile.runs[run + 1];
            }
            Arrays.fill(into.cells, at, end, (char) Looks.AIR);
        }
    }

    /** How high the runs of a part reach, so that everything above is air. */
    int height(@NotNull Box part) {
        int height = 0;
        for (int i = 0; i < part.columns(); i++) {
            int x = part.x() + i % part.wide();
            int z = part.z() + i / part.wide();
            Tile tile = tile(x, z);
            int end = tile.starts[Tile.column(x, z) + 1];
            height = Math.max(height, end > tile.starts[Tile.column(x, z)] ? tile.runs[end - 1] : 0);
        }
        return height;
    }

    /** The kind of one cell. */
    int at(int x, int y, int z) {
        Tile tile = tile(x, z);
        int column = Tile.column(x, z);
        for (int run = tile.starts[column]; run < tile.starts[column + 1]; run += 2) {
            if (y < tile.runs[run + 1]) {
                return tile.runs[run];
            }
        }
        return Looks.AIR;
    }

    /** The layer above the highest cell of a column that is of such a kind, or 0. */
    int top(int x, int z, @NotNull IntPredicate kind) {
        Tile tile = tile(x, z);
        int column = Tile.column(x, z);
        for (int run = tile.starts[column + 1] - 2; run >= tile.starts[column]; run -= 2) {
            if (kind.test(tile.runs[run])) {
                return tile.runs[run + 1];
            }
        }
        return 0;
    }

    int bytes() {
        int bytes = 0;
        for (Tile tile : this.tiles) {
            bytes += tile == EMPTY ? 0 : (tile.starts.length * 2 + tile.runs.length) * 2 + 64;
        }
        return bytes;
    }

    /** Whether a cell is more than air or hidden. */
    static boolean isSomething(int kind) {
        return kind != Looks.AIR && kind < Looks.ROOM;
    }

    /** The lowest layer with something to see in all columns, or {@link #NOTHING}. */
    int lowest() {
        int lowest = NOTHING;
        for (Tile tile : this.tiles) {
            lowest = Math.min(lowest, tile.lowest);
        }
        return lowest;
    }
}
