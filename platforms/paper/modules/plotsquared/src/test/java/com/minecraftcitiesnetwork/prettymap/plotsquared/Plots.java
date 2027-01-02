package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** Made-up plots of 42 blocks, with roads of 7 blocks between them. */
final class Plots {

    static final UUID STEVE = new UUID(1, 1);
    static final UUID ALEX = new UUID(2, 2);
    static final UUID GHOST = new UUID(3, 3);
    /** The new year of 2026. */
    static final long NEW_YEAR = 1_767_225_600_000L;
    static final PlotGrid GRID = new PlotGrid(new Rectangle(-45, -45, -3, -3), 49, 49);
    static final AreaFacts.Limits ENDLESS = new AreaFacts.Limits(null, Integer.MAX_VALUE);

    private Plots() {
    }

    static AreaFacts area(PlotFacts... plots) {
        return new AreaFacts("plots", "", List.of(plots), GRID, ENDLESS, 0);
    }

    static PlotFacts plot(int x, int y) {
        return plot(GRID, x, y, 0);
    }

    static PlotFacts plot(PlotGrid grid, int x, int y, int merged) {
        return new PlotFacts(x, y, grid.of(x, y), merged, STEVE, "", NEW_YEAR, List.of(), List.of(), List.of(), 0, 0, "", "", false, true, null);
    }

    /** All plots at these ids, each merged with its neighbours among them. */
    static List<PlotFacts> merged(PlotGrid grid, String... ids) {
        Set<String> all = Set.of(ids);
        List<PlotFacts> plots = new ArrayList<>();
        for (String id : ids) {
            int x = Integer.parseInt(id.split(";")[0]);
            int y = Integer.parseInt(id.split(";")[1]);
            plots.add(plot(grid, x, y, (all.contains(x + ";" + (y - 1)) ? PlotFacts.NORTH : 0) | (all.contains(x + 1 + ";" + y) ? PlotFacts.EAST : 0)
                    | (all.contains(x + ";" + (y + 1)) ? PlotFacts.SOUTH : 0) | (all.contains(x - 1 + ";" + y) ? PlotFacts.WEST : 0)));
        }
        return plots;
    }

    static List<PlotFacts> each(List<PlotFacts> plots, UnaryOperator<PlotFacts> change) {
        return plots.stream().map(change).toList();
    }

    static PlotFacts of(PlotFacts plot, UUID owner, String alias) {
        return new PlotFacts(plot.x(), plot.y(), plot.land(), plot.merged(), owner, alias, plot.claimed(), plot.trusted(), plot.members(), plot.denied(),
                plot.price(), plot.done(), plot.description(), plot.cluster(), plot.hidesInfo(), plot.canVisit(), plot.rating());
    }

    /** One of which there is something to say about everything. */
    static PlotFacts full(int x, int y, UUID owner, String alias, boolean hidesInfo, boolean canVisit) {
        return new PlotFacts(x, y, GRID.of(x, y), 0, owner, alias, NEW_YEAR, List.of(ALEX, GHOST), List.of(PlotCards.EVERYBODY), List.of(new UUID(4, 4)),
                1234.5, NEW_YEAR / 1000 + 86_400, "A *fine* house", "Old Town", hidesInfo, canVisit, new PlotFacts.Rating(7.54, 10, false));
    }
}
