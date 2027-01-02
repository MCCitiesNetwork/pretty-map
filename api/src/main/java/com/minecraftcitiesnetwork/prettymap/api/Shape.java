package com.minecraftcitiesnetwork.prettymap.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Where a marker is and what form it has. All numbers are blocks, in the world's own coordinates. */
public sealed interface Shape {

    /** The farthest place from the middle of a world that there can be. */
    int FARTHEST = 30_000_000;
    int MOST_POINTS = 10_000;
    int MOST_CORNERS = 10_000;

    /** A place. */
    record Point(double x, double y, double z) implements Shape {

        public Point {
            check(x, y, z);
        }
    }

    /** From point to point, through the air. */
    record Line(@NotNull List<Point> points) implements Shape {

        public Line {
            points = List.copyOf(points);
            check(points.size() >= 2 && points.size() <= MOST_POINTS, "A line needs 2 to " + MOST_POINTS + " points");
        }
    }

    /** A place seen from above. */
    record Corner(double x, double z) {

        public Corner {
            check(x, z);
        }
    }

    /**
     * A piece of land, or a room above it.
     *
     * @param corners its outline, in any direction. The last corner is joined with the first
     * @param holes   outlines of what is left out
     * @param from    the height of its floor
     * @param to      the height of its top. The same as {@code from} makes it flat
     */
    record Area(@NotNull List<Corner> corners, @NotNull List<List<Corner>> holes, double from, double to)
            implements Shape {

        public Area {
            corners = List.copyOf(corners);
            holes = holes.stream().map(List::copyOf).toList();
            check(from, to);
            check(from <= to, "The floor of an area must not be above its top");
            checkCorners(corners, holes);
        }
    }

    /**
     * A piece of land, as high as the ground is there.
     *
     * @param corners its outline, in any direction. The last corner is joined with the first
     * @param holes   outlines of what is left out
     */
    record Ground(@NotNull List<Corner> corners, @NotNull List<List<Corner>> holes) implements Shape {

        public Ground {
            corners = List.copyOf(corners);
            holes = holes.stream().map(List::copyOf).toList();
            checkCorners(corners, holes);
        }

        /** Without holes. */
        public Ground(@NotNull List<Corner> corners) {
            this(corners, List.of());
        }
    }

    /** A round area. {@code from} and {@code to} are the heights of its floor and top, as in {@link Area}. */
    record Circle(double x, double z, double radius, double from, double to) implements Shape {

        public Circle {
            check(x, z, radius, from, to);
            check(radius > 0, "A circle needs a radius");
            check(from <= to, "The floor of a circle must not be above its top");
        }
    }

    private static void checkCorners(@NotNull List<Corner> corners, @NotNull List<List<Corner>> holes) {
        check(corners.size() >= 3 && holes.stream().allMatch(hole -> hole.size() >= 3),
                "An area and its holes need at least 3 corners");
        check(corners.size() + holes.stream().mapToInt(List::size).sum() <= MOST_CORNERS,
                "An area can have " + MOST_CORNERS + " corners");
    }

    private static void check(double... numbers) {
        for (double number : numbers) {
            // The text only when it is needed, as this is done for each corner. Written like this, it also finds what is no number
            if (!(Math.abs(number) <= FARTHEST)) {
                throw new IllegalArgumentException("There is no such place in a world: " + number);
            }
        }
    }

    private static void check(boolean isRight, @NotNull String otherwise) {
        if (!isRight) {
            throw new IllegalArgumentException(otherwise);
        }
    }
}
