package com.minecraftcitiesnetwork.prettymap.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

/**
 * Something on the map: a point, a line, or an area. It never changes; to change what is on the map, put another
 * marker under the same id. Make one with {@link #point}, {@link #line}, {@link #area}, {@link #ground},
 * {@link #box} or {@link #circle}, and see {@link Builder} for what the parts mean.
 */
public record Marker(@NotNull Shape shape, @NotNull String label, @NotNull String detail, @NotNull String icon,
                     int colour, int fill, double fillOpacity, double width, double size, int importance,
                     double nearest, double farthest) {

    private static final String MARKS = "\\*[]";
    private static final int LONGEST_LABEL = 100;
    private static final int LONGEST_DETAIL = 2_000;
    /** Farther than anybody can look. */
    private static final double ANY_DISTANCE = 1e9;

    /** Use the builder. What is too long or too large is cut. */
    public Marker {
        Objects.requireNonNull(shape);
        Objects.requireNonNull(icon);
        label = label.length() > LONGEST_LABEL ? label.substring(0, LONGEST_LABEL - 1) + "…" : label;
        detail = detail.length() > LONGEST_DETAIL ? detail.substring(0, LONGEST_DETAIL) : detail;
        colour &= 0xFFFFFF;
        fill &= 0xFFFFFF;
        fillOpacity = within(fillOpacity, 0, 1);
        width = within(width, 0, 20);
        size = within(size, .5, 3);
        nearest = within(nearest, 0, ANY_DISTANCE);
        farthest = within(farthest, nearest, ANY_DISTANCE);
    }

    private static double within(double value, double least, double most) {
        // What is not a number at all becomes the least
        return value >= least ? Math.min(value, most) : least;
    }

    public static @NotNull Builder point(double x, double y, double z) {
        return new Builder(new Shape.Point(x, y, z));
    }

    public static @NotNull Builder line(@NotNull List<Shape.Point> points) {
        return new Builder(new Shape.Line(points));
    }

    /** A flat area. It lies at one height, however the land goes up and down. */
    public static @NotNull Builder area(@NotNull List<Shape.Corner> corners, double height) {
        return area(corners, height, height);
    }

    /**
     * An area that is painted onto whatever stands there: the ground, however steep, and also roofs and trees. For land that
     * belongs to somebody from the bottom of the world to the sky.
     */
    public static @NotNull Builder ground(@NotNull List<Shape.Corner> corners) {
        return new Builder(new Shape.Ground(corners));
    }

    /** An area with walls. */
    public static @NotNull Builder area(@NotNull List<Shape.Corner> corners, double from, double to) {
        return new Builder(new Shape.Area(corners, List.of(), from, to));
    }

    /**
     * All blocks from one corner to the other, as plugins keep their regions. Both blocks are inside, so the box ends
     * at their far sides.
     */
    public static @NotNull Builder box(int x1, int y1, int z1, int x2, int y2, int z2) {
        double west = Math.min(x1, x2);
        double east = Math.max(x1, x2) + 1.0;
        double north = Math.min(z1, z2);
        double south = Math.max(z1, z2) + 1.0;
        return area(List.of(new Shape.Corner(west, north), new Shape.Corner(east, north),
                new Shape.Corner(east, south), new Shape.Corner(west, south)), Math.min(y1, y2), Math.max(y1, y2) + 1.0);
    }

    /** A flat circle. */
    public static @NotNull Builder circle(double x, double z, double radius, double height) {
        return circle(x, z, radius, height, height);
    }

    /** A circle with a wall. */
    public static @NotNull Builder circle(double x, double z, double radius, double from, double to) {
        return new Builder(new Shape.Circle(x, z, radius, from, to));
    }

    /**
     * Makes any text safe to use inside a detail, so that stars and brackets in it are shown as they are. Use it for
     * whatever players have written.
     */
    public static @NotNull String plain(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (MARKS.indexOf(text.charAt(i)) >= 0) {
                return escape(text);
            }
        }
        // As nearly always, and thousands of markers are made at once
        return text;
    }

    private static @NotNull String escape(@NotNull String text) {
        StringBuilder safe = new StringBuilder();
        for (char letter : text.toCharArray()) {
            safe.append(MARKS.indexOf(letter) < 0 ? "" : "\\").append(letter);
        }
        return safe.toString();
    }

    /** Starts from this marker, to change some of it. */
    public @NotNull Builder toBuilder() {
        return new Builder(this);
    }

    /** Puts a marker together. Whatever is not set has a sensible default. */
    public static final class Builder {

        private Shape shape;
        private String label = "";
        private String detail = "";
        private String icon = "";
        private int colour = 0x2F7DE1;
        private int fill = -1;
        private double fillOpacity = .25;
        private double width = 2;
        private double size = 1;
        private int importance;
        private double nearest;
        private double farthest = ANY_DISTANCE;

        private Builder(@NotNull Shape shape) {
            this.shape = shape;
        }

        private Builder(@NotNull Marker from) {
            this.shape = from.shape;
            this.label = from.label;
            this.detail = from.detail;
            this.icon = from.icon;
            this.colour = from.colour;
            this.fill = from.fill;
            this.fillOpacity = from.fillOpacity;
            this.width = from.width;
            this.size = from.size;
            this.importance = from.importance;
            this.nearest = from.nearest;
            this.farthest = from.farthest;
        }

        /** Leaves a piece out of an area. */
        public @NotNull Builder hole(@NotNull List<Shape.Corner> corners) {
            this.shape = switch (this.shape) {
                case Shape.Area area -> new Shape.Area(area.corners(), and(area.holes(), corners), area.from(), area.to());
                case Shape.Ground ground -> new Shape.Ground(ground.corners(), and(ground.holes(), corners));
                default -> throw new IllegalStateException("Only areas with corners can have holes");
            };
            return this;
        }

        private static @NotNull List<List<Shape.Corner>> and(@NotNull List<List<Shape.Corner>> holes, @NotNull List<Shape.Corner> hole) {
            List<List<Shape.Corner>> all = new ArrayList<>(holes);
            all.add(hole);
            return all;
        }

        /**
         * Its name, as plain text of up to 100 characters. A point shows it on the map where there is room, and lines
         * and areas when they are clicked.
         */
        public @NotNull Builder label(@NotNull String text) {
            this.label = text;
            return this;
        }

        /**
         * What a click shows below the name, up to 2000 characters. {@code **bold**}, {@code *slanted*}, line breaks and
         * {@code [links](https://example.com)} work, and a backslash before any character shows it as it is. HTML is
         * shown as plain text. Put what players have written through {@link Marker#plain}.
         */
        public @NotNull Builder detail(@NotNull String text) {
            this.detail = text;
            return this;
        }

        /**
         * The picture of a point: {@code dot}, {@code none} for a label alone, the name of a file in PrettyMap's folder
         * {@code icons} without its ending, or what {@link PrettyMapApi#addIcon} returned. Without one a point is a dot.
         */
        public @NotNull Builder icon(@NotNull String name) {
            this.icon = name;
            return this;
        }

        /** The colour of the dot, the line or the outline, as 0xRRGGBB. */
        public @NotNull Builder colour(int rgb) {
            this.colour = rgb;
            return this;
        }

        /**
         * The colour of an area, as 0xRRGGBB, and how much it covers, from 0 to 1. Without it an area has a light shade
         * of its outline.
         */
        public @NotNull Builder fill(int rgb, double opacity) {
            this.fill = rgb & 0xFFFFFF;
            this.fillOpacity = opacity;
            return this;
        }

        /** How thick the line or outline is, in pixels up to 20. 0 leaves an outline out. */
        public @NotNull Builder width(double pixels) {
            this.width = pixels;
            return this;
        }

        /** Makes the picture and the label of a point larger or smaller, from 0.5 to 3. */
        public @NotNull Builder size(double times) {
            this.size = times;
            return this;
        }

        /** Where there is no room for all points, those with higher numbers are shown. The default is 0. */
        public @NotNull Builder importance(int number) {
            this.importance = number;
            return this;
        }

        /** Shows the marker only while it is this many blocks away from the eye. */
        public @NotNull Builder distance(double nearest, double farthest) {
            this.nearest = nearest;
            this.farthest = farthest;
            return this;
        }

        public @NotNull Marker build() {
            return new Marker(this.shape, this.label, this.detail, this.icon, this.colour,
                    this.fill < 0 ? this.colour : this.fill, this.fillOpacity, this.width, this.size, this.importance,
                    this.nearest, this.farthest);
        }
    }
}
