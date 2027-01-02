package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlotGroupTest {

    private static final PlotGrid WITHOUT_ROADS = new PlotGrid(new Rectangle(0, 0, 10, 10), 10, 10);

    private static List<PlotGroup> groups(List<PlotFacts> plots) {
        return PlotGroup.join(plots).stream().map(PlotGroup::of).toList();
    }

    private static PlotGroup only(List<PlotFacts> plots) {
        List<PlotGroup> groups = groups(plots);
        Assertions.assertEquals(1, groups.size());
        Assertions.assertEquals(1, groups.getFirst().pieces().size());
        return groups.getFirst();
    }

    private static Set<Shape.Corner> corners(double... numbers) {
        Set<Shape.Corner> corners = new HashSet<>();
        for (int i = 0; i < numbers.length; i += 2) {
            corners.add(new Shape.Corner(numbers[i], numbers[i + 1]));
        }
        return corners;
    }

    private static void check(PlotGroup group, Set<Shape.Corner> outline) {
        List<Shape.Corner> corners = group.pieces().getFirst().corners();
        Assertions.assertEquals(outline, Set.copyOf(corners));
        Assertions.assertEquals(outline.size(), corners.size(), "each corner is there once");
    }

    @Test
    void aPlotEndsWhereItsWallBegins() {
        PlotGroup plot = only(List.of(Plots.plot(1, 1)));
        check(plot, corners(4, 4, 46, 4, 46, 46, 4, 46));
        Assertions.assertEquals(42 * 42, plot.area());
        Assertions.assertTrue(plot.isBox());
    }

    @Test
    void twoPlotsHaveTheRoadBetweenThem() {
        PlotGroup two = only(Plots.merged(Plots.GRID, "1;1", "2;1"));
        check(two, corners(4, 4, 95, 4, 95, 46, 4, 46));
        Assertions.assertEquals(91 * 42, two.area());
        Assertions.assertEquals(new Shape.Corner(49.5, 25), two.middle());
    }

    @Test
    void fourPlotsHaveTheCrossing() {
        PlotGroup four = only(Plots.merged(Plots.GRID, "0;0", "1;0", "0;1", "1;1"));
        check(four, corners(-45, -45, 46, -45, 46, 46, -45, 46));
        Assertions.assertEquals(91 * 91, four.area());
        Assertions.assertTrue(four.isBox());
        Assertions.assertEquals("0;0", four.first().id());
    }

    @Test
    void anLHasSixCornersAndNotTheCrossing() {
        PlotGroup bent = only(Plots.merged(Plots.GRID, "1;1", "1;2", "2;2"));
        check(bent, corners(4, 4, 46, 4, 46, 53, 95, 53, 95, 95, 4, 95));
        Assertions.assertFalse(bent.isBox());
        Assertions.assertEquals(3 * 42 * 42 + 2 * 7 * 42, bent.area());
        Assertions.assertEquals("1;1", bent.first().id());
    }

    @Test
    void aRingHasAHoleWithTheRoadsAroundThePlotInIt() {
        PlotGroup ring = only(Plots.merged(Plots.GRID, "1;1", "2;1", "3;1", "1;2", "3;2", "1;3", "2;3", "3;3"));
        check(ring, corners(4, 4, 144, 4, 144, 144, 4, 144));
        List<List<Shape.Corner>> holes = ring.pieces().getFirst().holes();
        Assertions.assertEquals(1, holes.size());
        Assertions.assertEquals(corners(46, 46, 102, 46, 102, 102, 46, 102), Set.copyOf(holes.getFirst()));
        Assertions.assertEquals(140 * 140 - 56 * 56, ring.area());
    }

    @Test
    void withoutRoadsNoCornerIsThereTwice() {
        check(only(Plots.merged(WITHOUT_ROADS, "0;0", "1;0")), corners(0, 0, 20, 0, 20, 10, 0, 10));
        check(only(Plots.merged(WITHOUT_ROADS, "0;0", "0;1", "1;1")), corners(0, 0, 10, 0, 10, 10, 20, 10, 20, 20, 0, 20));
        Assertions.assertEquals(List.of(), only(Plots.merged(WITHOUT_ROADS, "0;0", "1;0", "0;1", "1;1")).pieces().getFirst().holes());
    }

    @Test
    void plotsAreMergedOnlyWhenBothSaySo() {
        List<PlotFacts> plots = List.of(Plots.plot(Plots.GRID, 1, 1, PlotFacts.EAST), Plots.plot(2, 1), Plots.plot(Plots.GRID, 3, 1, PlotFacts.EAST));
        Assertions.assertEquals(List.of(1, 1, 1), groups(plots).stream().map(group -> group.plots().size()).toList());
    }

    @Test
    void neighboursThatAreNotMergedStayApart() {
        List<PlotFacts> plots = new ArrayList<>(Plots.merged(Plots.GRID, "1;1", "2;1"));
        plots.addAll(Plots.merged(Plots.GRID, "1;2", "2;2"));
        Assertions.assertEquals(2, groups(plots).size());
    }

    @Test
    void anyShapeCoversWhatPlotSquaredGivesIt() {
        Random random = new Random(7);
        for (int round = 0; round < 300; round++) {
            String[] ids = IntStream.range(0, 49).filter(ignored -> random.nextInt(10) < 6).mapToObj(i -> i % 7 - 3 + ";" + (i / 7 - 3)).toArray(String[]::new);
            for (PlotGroup group : groups(Plots.merged(Plots.GRID, ids))) {
                double covered = group.pieces().stream().mapToDouble(piece -> size(piece.corners()) - piece.holes().stream().mapToDouble(PlotGroupTest::size).sum()).sum();
                Assertions.assertEquals(group.area(), covered);
                Assertions.assertEquals(land(group), covered);
            }
        }
    }

    /** Counted another way: plots, roads between two of them, and crossings between four. */
    private static long land(PlotGroup group) {
        Set<String> all = new HashSet<>();
        group.plots().forEach(plot -> all.add(plot.id()));
        long land = 0;
        for (PlotFacts plot : group.plots()) {
            boolean hasEast = all.contains(plot.x() + 1 + ";" + plot.y());
            boolean hasSouth = all.contains(plot.x() + ";" + (plot.y() + 1));
            land += 42 * 42 + (hasEast ? 7 * 42 : 0) + (hasSouth ? 7 * 42 : 0)
                    + (hasEast && hasSouth && all.contains(plot.x() + 1 + ";" + (plot.y() + 1)) ? 49 : 0);
        }
        return land;
    }

    private static double size(List<Shape.Corner> ring) {
        double twice = 0;
        for (int i = 0; i < ring.size(); i++) {
            Shape.Corner next = ring.get((i + 1) % ring.size());
            twice += ring.get(i).x() * next.z() - next.x() * ring.get(i).z();
        }
        return Math.abs(twice) / 2;
    }
}
