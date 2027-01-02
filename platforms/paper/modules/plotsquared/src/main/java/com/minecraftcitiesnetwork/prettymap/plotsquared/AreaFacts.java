package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One of PlotSquared's plot areas. A world is one, or has several.
 *
 * @param world  the name of the world
 * @param part   the name of the area. Empty when it is the whole world
 * @param plots  those that belong to somebody
 * @param grid   null when nobody can say where free plots lie
 * @param limits which plots there can be
 * @param price  what it costs to claim a plot. 0 when it costs nothing or not always the same
 */
record AreaFacts(@NotNull String world, @NotNull String part, @NotNull List<PlotFacts> plots, @Nullable PlotGrid grid,
                 @NotNull Limits limits, double price) {

    /**
     * @param ids    the first and the last plot, as a rectangle of ids. Null when there is no end
     * @param border how far from the middle of the world plots can be
     */
    record Limits(@Nullable Rectangle ids, int border) {
    }

    /** How PlotSquared's commands call a plot from anywhere on the server. */
    @NotNull String address(@NotNull PlotFacts plot) {
        return this.world + ";" + key(plot.id());
    }

    /** What tells its plots from those of other areas in the same world. */
    @NotNull String key(@NotNull String id) {
        return this.part.isEmpty() ? id : this.part + ";" + id;
    }
}
