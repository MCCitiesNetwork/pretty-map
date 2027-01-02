package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Turns the highest thing of every column into one height and one colour per 8 x 8 blocks. */
final class GroundSums {

    /** The columns it is about, on multiples of 8, counted from the first column of the patch. */
    private final Box box;
    private final int[] heights;
    private final float[][] sums;
    /** What floats above each column. Null while nothing does, as almost everywhere. */
    private long[] floating;

    GroundSums(@NotNull Box box) {
        this.box = box;
        this.heights = new int[box.columns()];
        this.sums = new float[4][box.columns() / Patch.Ground.SPOT / Patch.Ground.SPOT];
    }

    void add(int x, int z, int height, float red, float green, float blue) {
        if (height == 0 || x < this.box.x() || z < this.box.z() || x >= this.box.endX() || z >= this.box.endZ()) {
            return;
        }
        int column = x - this.box.x();
        int row = z - this.box.z();
        this.heights[row * this.box.wide() + column] = height;
        int spot = row / Patch.Ground.SPOT * (this.box.wide() / Patch.Ground.SPOT) + column / Patch.Ground.SPOT;
        this.sums[0][spot] += red;
        this.sums[1][spot] += green;
        this.sums[2][spot] += blue;
        this.sums[3][spot]++;
    }

    /** @param bottom the height where it begins; below that is air */
    void addFloating(int x, int z, int top, int bottom, float red, float green, float blue) {
        if (x < this.box.x() || z < this.box.z() || x >= this.box.endX() || z >= this.box.endZ()) {
            return;
        }
        if (this.floating == null) {
            this.floating = new long[this.box.columns()];
        }
        this.floating[(z - this.box.z()) * this.box.wide() + x - this.box.x()] = Floating.of(top, bottom,
                Math.round(red) << 16 | Math.round(green) << 8 | Math.round(blue));
    }

    private long @NotNull [] floating() {
        long[] now = this.floating;
        for (int part = Patch.Ground.SPOT, wide = this.box.wide(); now != null && part > 1; part /= 2, wide /= 2) {
            long[] half = new long[now.length / 4];
            for (int i = 0; i < half.length; i++) {
                int at = i / (wide / 2) * 2 * wide + i % (wide / 2) * 2;
                half[i] = Floating.half(now[at], now[at + 1], now[at + wide], now[at + wide + 1]);
            }
            now = half;
        }
        return now == null ? new long[this.sums[0].length] : now;
    }

    @NotNull Patch.Ground finish() {
        int[] now = this.heights;
        for (int part = Patch.Ground.SPOT, wide = this.box.wide(); part > 1; part /= 2, wide /= 2) {
            now = half(now, wide);
        }
        short[] heights = new short[now.length];
        int[] colours = new int[now.length];
        for (int i = 0; i < now.length; i++) {
            heights[i] = (short) now[i];
            float count = this.sums[3][i];
            colours[i] = count == 0 ? 0 : Math.round(this.sums[0][i] / count) << 16
                    | Math.round(this.sums[1][i] / count) << 8 | Math.round(this.sums[2][i] / count);
        }
        return new Patch.Ground(this.box.x() / Patch.Ground.SPOT, this.box.z() / Patch.Ground.SPOT,
                this.box.wide() / Patch.Ground.SPOT, heights, colours, floating());
    }

    /** The second highest of every four: a single mast does not make a tower, and a gap does not make a hole. */
    static int @NotNull [] half(int @NotNull [] heights, int wide) {
        int[] out = new int[heights.length / 4];
        int[] four = new int[4];
        for (int i = 0; i < out.length; i++) {
            int at = i / (wide / 2) * 2 * wide + i % (wide / 2) * 2;
            four[0] = heights[at];
            four[1] = heights[at + 1];
            four[2] = heights[at + wide];
            four[3] = heights[at + wide + 1];
            Arrays.sort(four);
            out[i] = four[2];
        }
        return out;
    }
}
