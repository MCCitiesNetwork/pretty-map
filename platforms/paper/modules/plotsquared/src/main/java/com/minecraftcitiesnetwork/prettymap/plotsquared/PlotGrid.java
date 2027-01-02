package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.util.function.BiFunction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where the plots of an area lie, also those that nobody has.
 *
 * @param first the land of the plot 0;0
 * @param stepX how many blocks farther east the next one begins
 */
record PlotGrid(@NotNull Rectangle first, int stepX, int stepZ) {

    private static final int[][] SAMPLES = {{1, 0}, {0, 1}, {-7, 5}, {40, -31}};

    /** Null when plots do not lie in rows, as another plugin may make them any way it likes. */
    static @Nullable PlotGrid find(@NotNull BiFunction<Integer, Integer, Rectangle> plots) {
        Rectangle first = plots.apply(0, 0);
        Rectangle next = plots.apply(1, 1);
        PlotGrid grid = new PlotGrid(first, next.west() - first.west(), next.north() - first.north());
        if (grid.stepX <= 0 || grid.stepZ <= 0 || first.area() <= 0) {
            return null;
        }
        for (int[] sample : SAMPLES) {
            if (!grid.of(sample[0], sample[1]).equals(plots.apply(sample[0], sample[1]))) {
                return null;
            }
        }
        return grid;
    }

    @NotNull Rectangle of(int x, int y) {
        int east = x * this.stepX;
        int south = y * this.stepZ;
        return new Rectangle(this.first.west() + east, this.first.north() + south, this.first.east() + east, this.first.south() + south);
    }
}
