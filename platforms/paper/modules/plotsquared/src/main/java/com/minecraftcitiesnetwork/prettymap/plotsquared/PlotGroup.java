package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.Piece;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plots that were merged into one, or a single one, with the roads between them.
 *
 * @param plots  the one that PlotSquared takes for the first, and then the others
 * @param pieces the land. It is one piece unless it has more corners than a marker can have
 * @param box    the smallest rectangle around it
 * @param area   how many blocks it covers
 * @param middle the place in it that is closest to the middle of the box
 */
record PlotGroup(@NotNull List<PlotFacts> plots, @NotNull List<Outline> pieces, @NotNull Rectangle box, long area, @NotNull Shape.Corner middle) {

    /** Any large odd number. */
    private static final long MIX = 0x9E37_79B9_7F4A_7C15L;

    /** @param holes what of the land inside belongs to others */
    record Outline(@NotNull List<Shape.Corner> corners, @NotNull List<List<Shape.Corner>> holes) {
    }

    /** Another number for each plot. Java adds both halves of it up, and without mixing them most plots of a square would be the same to a map. */
    private static long key(int x, int y) {
        return Blocks.at(x, y) * MIX;
    }

    /** Which plots of an area are merged. In each list the one comes first that PlotSquared takes for the first. */
    static @NotNull List<List<PlotFacts>> join(@NotNull Collection<PlotFacts> plots) {
        Map<Long, PlotFacts> merged = new HashMap<>();
        for (PlotFacts plot : plots) {
            // Most are not, and there can be many thousands
            if (plot.merged() != 0) {
                merged.put(key(plot.x(), plot.y()), plot);
            }
        }
        Set<PlotFacts> taken = Collections.newSetFromMap(new IdentityHashMap<>());
        List<List<PlotFacts>> groups = new ArrayList<>();
        for (PlotFacts plot : plots) {
            if (plot.merged() == 0) {
                groups.add(List.of(plot));
            } else if (!taken.contains(plot)) {
                List<PlotFacts> joined = joinedWith(plot, merged);
                taken.addAll(joined);
                groups.add(joined);
            }
        }
        return groups;
    }

    /** @param joined one of the lists of {@link #join} */
    static @NotNull PlotGroup of(@NotNull List<PlotFacts> joined) {
        return joined.size() == 1 ? single(joined.getFirst()) : merged(joined);
    }

    private static @NotNull PlotGroup single(@NotNull PlotFacts plot) {
        Rectangle land = plot.land();
        return new PlotGroup(List.of(plot), List.of(new Outline(land.corners(), List.of())), land, land.area(), land.middle());
    }

    private static @NotNull List<PlotFacts> joinedWith(@NotNull PlotFacts first, @NotNull Map<Long, PlotFacts> all) {
        Set<PlotFacts> joined = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<PlotFacts> waiting = new ArrayDeque<>(List.of(first));
        joined.add(first);
        while (!waiting.isEmpty()) {
            PlotFacts plot = waiting.remove();
            Stream.of(next(plot, PlotFacts.NORTH, all), next(plot, PlotFacts.EAST, all), next(plot, PlotFacts.SOUTH, all),
                    next(plot, PlotFacts.WEST, all)).filter(Objects::nonNull).filter(joined::add).forEach(waiting::add);
        }
        return joined.stream().sorted(Comparator.comparingInt(PlotFacts::y).thenComparingInt(PlotFacts::x)).toList();
    }

    /** The plot that this one is merged with on a side. Both have to say so, or PlotSquared does not count it either. */
    private static @Nullable PlotFacts next(@NotNull PlotFacts plot, int side, @NotNull Map<Long, PlotFacts> all) {
        if (!plot.isMerged(side)) {
            return null;
        }
        PlotFacts next = switch (side) {
            case PlotFacts.NORTH -> all.get(key(plot.x(), plot.y() - 1));
            case PlotFacts.EAST -> all.get(key(plot.x() + 1, plot.y()));
            case PlotFacts.SOUTH -> all.get(key(plot.x(), plot.y() + 1));
            default -> all.get(key(plot.x() - 1, plot.y()));
        };
        int back = switch (side) {
            case PlotFacts.NORTH -> PlotFacts.SOUTH;
            case PlotFacts.EAST -> PlotFacts.WEST;
            case PlotFacts.SOUTH -> PlotFacts.NORTH;
            default -> PlotFacts.EAST;
        };
        return next != null && next.isMerged(back) ? next : null;
    }

    /**
     * Plots and roads are the squares of a finer grid: plots have even numbers in it, and roads and crossings the odd ones between.
     */
    private static @NotNull PlotGroup merged(@NotNull List<PlotFacts> plots) {
        Map<Long, PlotFacts> all = new HashMap<>();
        Edges edges = new Edges(new HashMap<>(), new HashMap<>());
        for (PlotFacts plot : plots) {
            all.put(key(plot.x(), plot.y()), plot);
            edges.x.put(2 * plot.x(), plot.land().west());
            edges.x.put(2 * plot.x() + 1, plot.land().east());
            edges.z.put(2 * plot.y(), plot.land().north());
            edges.z.put(2 * plot.y() + 1, plot.land().south());
        }
        Set<Long> squares = new HashSet<>();
        for (PlotFacts plot : plots) {
            PlotFacts east = next(plot, PlotFacts.EAST, all);
            PlotFacts south = next(plot, PlotFacts.SOUTH, all);
            squares.add(Blocks.at(2 * plot.x(), 2 * plot.y()));
            if (east != null) {
                squares.add(Blocks.at(2 * plot.x() + 1, 2 * plot.y()));
            }
            if (south != null) {
                squares.add(Blocks.at(2 * plot.x(), 2 * plot.y() + 1));
            }
            // Where roads cross, the land belongs to somebody only when all four plots around do
            if (east != null && south != null && next(east, PlotFacts.SOUTH, all) != null && next(south, PlotFacts.EAST, all) != null) {
                squares.add(Blocks.at(2 * plot.x() + 1, 2 * plot.y() + 1));
            }
        }
        List<Rectangle> land = squares.stream().map(edges::land).toList();
        Rectangle box = new Rectangle(land.stream().mapToInt(Rectangle::west).min().orElseThrow(),
                land.stream().mapToInt(Rectangle::north).min().orElseThrow(), land.stream().mapToInt(Rectangle::east).max().orElseThrow(),
                land.stream().mapToInt(Rectangle::south).max().orElseThrow());
        Shape.Corner wanted = box.middle();
        Shape.Corner middle = land.stream().map(Rectangle::middle).min(Comparator.comparingDouble((Shape.Corner place) ->
                Math.hypot(place.x() - wanted.x(), place.z() - wanted.z())).thenComparingDouble(Shape.Corner::z)
                .thenComparingDouble(Shape.Corner::x)).orElseThrow();
        List<Outline> pieces = Piece.of(Blocks.of(squares.stream().mapToLong(Long::longValue).toArray()), 1).stream()
                .map(piece -> new Outline(edges.ring(piece.outline()), piece.holes().stream().map(edges::ring)
                        .filter(hole -> !hole.isEmpty()).toList())).toList();
        return new PlotGroup(plots, pieces, box, land.stream().mapToLong(Rectangle::area).sum(), middle);
    }

    /** Where the lines of the finer grid lie in the world. */
    private record Edges(@NotNull Map<Integer, Integer> x, @NotNull Map<Integer, Integer> z) {

        private @NotNull Rectangle land(long square) {
            int x = Blocks.x(square);
            int z = Blocks.z(square);
            return new Rectangle(this.x.get(x), this.z.get(z), this.x.get(x + 1), this.z.get(z + 1));
        }

        /** Empty when nothing is left of it, as in areas without roads. */
        private @NotNull List<Shape.Corner> ring(@NotNull List<Shape.Corner> lines) {
            List<Shape.Corner> corners = new ArrayList<>(lines.stream()
                    .map(line -> new Shape.Corner(this.x.get((int) line.x()), this.z.get((int) line.z()))).toList());
            boolean isShorter = true;
            while (isShorter) {
                isShorter = false;
                for (int i = 0; i < corners.size() && !isShorter; i++) {
                    Shape.Corner before = corners.get((i + corners.size() - 1) % corners.size());
                    Shape.Corner here = corners.get(i);
                    Shape.Corner after = corners.get((i + 1) % corners.size());
                    if (before.x() == here.x() && here.x() == after.x() || before.z() == here.z() && here.z() == after.z()) {
                        corners.remove(i);
                        isShorter = true;
                    }
                }
            }
            return List.copyOf(corners);
        }
    }

    /** What stands on the sign of all of them. */
    @NotNull PlotFacts first() {
        return this.plots.getFirst();
    }

    boolean isBox() {
        return this.area == this.box.area();
    }

    /** Those of plots that were claimed apart and merged later can be several. */
    @NotNull List<UUID> owners() {
        return this.plots.stream().map(PlotFacts::owner).filter(Objects::nonNull).distinct().toList();
    }

    boolean is(@NotNull Predicate<PlotFacts> something) {
        return this.plots.stream().anyMatch(something);
    }
}
