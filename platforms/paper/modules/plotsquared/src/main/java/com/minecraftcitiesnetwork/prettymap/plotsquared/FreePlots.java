package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the plots that nobody has. A plot world has no end, so only those count that lie on drawn land. */
final class FreePlots {

    /** So that nobody waits for long where hardly any land is drawn or free. */
    private static final int MOST_LOOKS = 250_000;

    /** Knows which land is on the map. */
    @FunctionalInterface
    interface Drawn {

        boolean isDrawn(@NotNull String world, int x, int z);
    }

    private FreePlots() {
    }

    /**
     * The ids of free plots, those in the middle first.
     *
     * @param map where the map of this world can have land
     */
    static @NotNull List<int[]> of(@NotNull AreaFacts area, @NotNull Rectangle map, @NotNull Drawn drawn, int most) {
        PlotGrid grid = area.grid();
        if (grid == null || most == 0) {
            return List.of();
        }
        Rectangle ids = idsWithin(grid, map, area.limits().ids());
        if (ids.west() >= ids.east() || ids.north() >= ids.south()) {
            return List.of();
        }
        Rectangle all = area.limits().ids() == null ? new Rectangle(0, 0, 1, 1) : area.limits().ids();
        int middleX = Math.clamp((all.west() + all.east() - 1) / 2, ids.west(), ids.east() - 1);
        int middleY = Math.clamp((all.north() + all.south() - 1) / 2, ids.north(), ids.south() - 1);
        int rings = Math.max(Math.max(middleX - ids.west(), ids.east() - 1 - middleX), Math.max(middleY - ids.north(), ids.south() - 1 - middleY));
        Set<Long> taken = area.plots().stream().map(plot -> Blocks.at(plot.x(), plot.y())).collect(Collectors.toSet());
        List<int[]> free = new ArrayList<>();
        int looks = 0;
        for (int ring = 0; ring <= rings; ring++) {
            for (int y = Math.max(middleY - ring, ids.north()); y <= Math.min(middleY + ring, ids.south() - 1); y++) {
                // Only the first and the last row of a ring are full
                int step = Math.abs(y - middleY) == ring ? 1 : 2 * ring;
                for (int x = middleX - ring; x <= middleX + ring; x += step) {
                    if (x < ids.west() || x >= ids.east()) {
                        continue;
                    }
                    if (free.size() == most || ++looks > MOST_LOOKS) {
                        return free;
                    }
                    if (!taken.contains(Blocks.at(x, y)) && isOpen(area, grid.of(x, y), drawn)) {
                        free.add(new int[]{x, y});
                    }
                }
            }
        }
        return free;
    }

    private static boolean isOpen(@NotNull AreaFacts area, @NotNull Rectangle land, @NotNull Drawn drawn) {
        return land.reach() <= area.limits().border()
                && drawn.isDrawn(area.world(), (land.west() + land.east()) / 2, (land.north() + land.south()) / 2);
    }

    /** All ids of plots that can touch some land. */
    private static @NotNull Rectangle idsWithin(@NotNull PlotGrid grid, @NotNull Rectangle land, @Nullable Rectangle limits) {
        Rectangle ids = new Rectangle(Math.floorDiv(land.west() - grid.first().west(), grid.stepX()),
                Math.floorDiv(land.north() - grid.first().north(), grid.stepZ()),
                Math.floorDiv(land.east() - grid.first().west(), grid.stepX()) + 1,
                Math.floorDiv(land.south() - grid.first().north(), grid.stepZ()) + 1);
        return limits == null ? ids : new Rectangle(Math.max(ids.west(), limits.west()), Math.max(ids.north(), limits.north()),
                Math.min(ids.east(), limits.east()), Math.min(ids.south(), limits.south()));
    }
}
