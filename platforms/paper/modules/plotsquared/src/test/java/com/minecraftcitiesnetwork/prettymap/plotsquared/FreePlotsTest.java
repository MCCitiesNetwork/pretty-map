package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class FreePlotsTest {

    private static final Rectangle MAP = new Rectangle(-500, -500, 500, 500);
    private static final FreePlots.Drawn ALL = (world, x, z) -> true;

    private static List<String> find(AreaFacts area, Rectangle map, FreePlots.Drawn drawn, int most) {
        return FreePlots.of(area, map, drawn, most).stream().map(id -> id[0] + ";" + id[1]).toList();
    }

    private static AreaFacts limited(Rectangle ids, int border) {
        return new AreaFacts("plots", "", List.of(), Plots.GRID, new AreaFacts.Limits(ids, border), 0);
    }

    @Test
    void thoseInTheMiddleComeFirstAndNobodysPlotIsAmongThem() {
        List<String> free = find(Plots.area(Plots.plot(0, 0), Plots.plot(1, 0)), MAP, ALL, 9);
        Assertions.assertEquals(9, free.size());
        Assertions.assertEquals(List.of("-1;-1", "0;-1", "1;-1", "-1;0", "-1;1", "0;1", "1;1"), free.subList(0, 7));
    }

    @Test
    void eachIsThereOnceAndNoneLiesOutsideTheMap() {
        List<String> free = find(Plots.area(), MAP, (world, x, z) -> Math.hypot(x, z) < 400, 100_000);
        Assertions.assertEquals(free.size(), free.stream().distinct().count());
        long inside = IntStream.rangeClosed(-20, 20).boxed().flatMap(x -> IntStream.rangeClosed(-20, 20).mapToObj(y -> Plots.GRID.of(x, y)))
                .filter(land -> Math.hypot((int) land.middle().x(), (int) land.middle().z()) < 400).count();
        Assertions.assertEquals(inside, free.size());
    }

    @Test
    void anAreaHasOnlyItsOwnPlots() {
        Assertions.assertEquals(List.of("6;6", "5;5", "6;5", "7;5", "5;6", "7;6", "5;7", "6;7", "7;7"), find(limited(new Rectangle(5, 5, 8, 8), Integer.MAX_VALUE), MAP, ALL, 99));
        Assertions.assertEquals(List.of(), find(limited(new Rectangle(50, 50, 60, 60), Integer.MAX_VALUE), MAP, ALL, 99));
    }

    @Test
    void nothingIsFreeBeyondTheBorder() {
        Assertions.assertEquals(Set.of("0;0", "1;0", "0;1", "1;1"), Set.copyOf(find(limited(null, 50), MAP, ALL, 99)));
    }

    @Test
    void noneAreAskedForAndNoneWhereNobodyKnowsHowPlotsLie() {
        Assertions.assertEquals(List.of(), find(Plots.area(), MAP, ALL, 0));
        Assertions.assertEquals(List.of(), find(new AreaFacts("plots", "", List.of(), null, Plots.ENDLESS, 0), MAP, ALL, 9));
        Assertions.assertNull(PlotGrid.find((x, y) -> new Rectangle(x * x, y, x * x + 1, y + 1)));
        Assertions.assertEquals(Plots.GRID, PlotGrid.find(Plots.GRID::of));
    }

    @Test
    void aHugeEmptyMapTakesNoTime() {
        Assertions.assertTimeout(Duration.ofSeconds(2), () ->
                find(Plots.area(), new Rectangle(-30_000_000, -30_000_000, 30_000_000, 30_000_000), (world, x, z) -> false, 1000));
    }
}
