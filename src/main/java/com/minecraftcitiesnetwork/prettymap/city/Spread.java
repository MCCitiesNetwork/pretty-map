package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Lets a mark spread from cell to cell, a number of steps far, but not into cells that stop it. */
final class Spread {

    private int[] now = new int[1 << 16];
    private int[] next = new int[1 << 16];
    private int count;
    /** Cells inside a column that have the mark from the beginning, beside others that may not. */
    private int[] more = new int[1 << 12];
    private int others;

    /**
     * Marks the open air below what floats, for all that is spread in this box from now on.
     *
     * @param bottom  the layer that the cells begin at
     * @param section how many cells wide a section is
     */
    void begin(byte @NotNull [] cells, @NotNull Box box, int height, int bottom, @NotNull OpenAir air, int section, int marks,
               int stop) {
        this.others = 0;
        for (int z = box.z() / section; z * section < box.endZ(); z++) {
            for (int x = box.x() / section; x * section < box.endX(); x++) {
                for (int left = air.at(x, z); left != 0; left &= left - 1) {
                    int y = Integer.numberOfTrailingZeros(left);
                    Box chunk = new Box(x * section, z * section, section, section).in(box);
                    for (int i = 0; i < chunk.columns(); i++) {
                        int cellX = chunk.x() + i % chunk.wide();
                        int cellZ = chunk.z() + i / chunk.wide();
                        int column = (cellZ - box.z()) * box.wide() + cellX - box.x();
                        boolean isEdge = isEdge(cellX, section, air.at(x - 1, z) >> y, air.at(x + 1, z) >> y)
                                || isEdge(cellZ, section, air.at(x, z - 1) >> y, air.at(x, z + 1) >> y);
                        for (int layer = Math.max(y * section, bottom); layer < Math.min((y + 1) * section, bottom + height); layer++) {
                            int at = column * height + layer - bottom;
                            if ((cells[at] & stop) == 0) {
                                cells[at] |= (byte) marks;
                                if (isEdge || isEdge(layer, section, air.at(x, z) << 1 >> y, air.at(x, z) >> y + 1)) {
                                    note(at);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Whether a cell lies next to a section that is not open. The lowest bit of both numbers says whether they are. */
    private static boolean isEdge(int cell, int section, int before, int after) {
        int in = cell % section;
        return in == 0 && (before & 1) == 0 || in == section - 1 && (after & 1) == 0;
    }

    private void note(int cell) {
        if (this.others == this.more.length) {
            this.more = Arrays.copyOf(this.more, this.others * 2);
        }
        this.more[this.others++] = cell;
    }

    /**
     * Cells lie column by column, each from the bottom up, in a box. {@link #begin} comes first.
     *
     * @param from the lowest cell of each column that has the mark already, as all cells above it do. Right below it
     *             must be a cell that stops the mark
     * @param below all cells lower than this have the mark already as well
     */
    void run(byte @NotNull [] cells, @NotNull Box box, int height, int @NotNull [] from, int @NotNull [] below, int mark,
             int stop, int steps) {
        this.count = 0;
        start(cells, box, height, from, below, mark, mark | stop);
        for (int i = 0; i < this.others; i++) {
            around(cells, this.more[i], box, height, mark, mark | stop);
        }
        for (int step = 1; step < steps && this.count > 0; step++) {
            int left = this.count;
            int[] old = this.now;
            this.now = this.next;
            this.next = old;
            this.count = 0;
            for (int i = 0; i < left; i++) {
                around(cells, this.now[i], box, height, mark, mark | stop);
            }
        }
    }

    /** Only cells beside a marked part of the next column can pass the mark on. */
    private void start(byte @NotNull [] cells, @NotNull Box box, int height, int @NotNull [] from, int @NotNull [] below,
                       int mark, int block) {
        int size = box.wide();
        for (int z = 0; z < box.deep(); z++) {
            for (int x = 0; x < size; x++) {
                int column = z * size + x;
                if (x > 0) {
                    sideways(cells, height, from, below, column, column - 1, mark, block);
                }
                if (x < size - 1) {
                    sideways(cells, height, from, below, column, column + 1, mark, block);
                }
                if (z > 0) {
                    sideways(cells, height, from, below, column, column - size, mark, block);
                }
                if (z < box.deep() - 1) {
                    sideways(cells, height, from, below, column, column + size, mark, block);
                }
            }
        }
    }

    private void sideways(byte @NotNull [] cells, int height, int @NotNull [] from, int @NotNull [] below, int column,
                          int other, int mark, int block) {
        for (int y = below[other]; y < below[column]; y++) {
            visit(cells, other * height + y, mark, block);
        }
        for (int y = from[column]; y < from[other]; y++) {
            visit(cells, other * height + y, mark, block);
        }
    }

    private void around(byte @NotNull [] cells, int i, @NotNull Box box, int height, int mark, int block) {
        int size = box.wide();
        int column = i / height;
        int y = i - column * height;
        int x = column % size;
        if (x > 0) {
            visit(cells, i - height, mark, block);
        }
        if (x < size - 1) {
            visit(cells, i + height, mark, block);
        }
        if (column >= size) {
            visit(cells, i - size * height, mark, block);
        }
        if (column < size * (box.deep() - 1)) {
            visit(cells, i + size * height, mark, block);
        }
        if (y > 0) {
            visit(cells, i - 1, mark, block);
        }
        if (y < height - 1) {
            visit(cells, i + 1, mark, block);
        }
    }

    private void visit(byte @NotNull [] cells, int i, int mark, int block) {
        if ((cells[i] & block) != 0) {
            return;
        }
        cells[i] |= (byte) mark;
        if (this.count == this.next.length) {
            this.next = Arrays.copyOf(this.next, this.count * 2);
        }
        this.next[this.count++] = i;
    }
}
