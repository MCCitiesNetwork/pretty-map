package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * A model as the game draws it by code: boxes, each wrapped in its part of one picture. Lengths are sixteenths of a
 * block. Every step gives a new model, so parts can be used again.
 */
final class BoxModel {

    /** One letter for each side, in the order of their numbers: west, east, down, up, north, south. */
    static final String ALL = "weduns";

    private final int pictureWide;
    private final int pictureHigh;
    private final List<Side> sides;

    private record Side(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv) {
    }

    /** Changes the corners of one side. */
    private interface Move {

        void apply(double @NotNull [] @NotNull [] corners);
    }

    private BoxModel(int pictureWide, int pictureHigh, @NotNull List<Side> sides) {
        this.pictureWide = pictureWide;
        this.pictureHigh = pictureHigh;
        this.sides = sides;
    }

    /** An empty model for pictures of this shape. */
    static @NotNull BoxModel on(int pictureWide, int pictureHigh) {
        return new BoxModel(pictureWide, pictureHigh, List.of());
    }

    /**
     * Adds a box.
     *
     * @param sides which of its sides to draw, as letters of {@link #ALL}
     * @param u     where its part of the picture begins, and {@code v} likewise
     * @param grow  how much larger it is on each side than its picture says
     */
    @NotNull BoxModel box(@NotNull String sides, int u, int v, double x, double y, double z, double wide, double high,
                          double deep, double grow) {
        List<Side> all = new ArrayList<>(this.sides);
        double[] from = {x - grow, y - grow, z - grow};
        double[] to = {x + wide + grow, y + high + grow, z + deep + grow};
        for (char letter : sides.toCharArray()) {
            int side = ALL.indexOf(letter);
            double[] part = unfolded(side, wide, high, deep);
            for (int i = 0; i < 4; i++) {
                part[i] = i % 2 == 0 ? (u + part[i]) * 16 / this.pictureWide : (v + part[i]) * 16 / this.pictureHigh;
            }
            all.add(new Side(Geometry.corners(side, from, to), Geometry.uv(part, 0)));
        }
        return new BoxModel(this.pictureWide, this.pictureHigh, all);
    }

    @NotNull BoxModel box(@NotNull String sides, int u, int v, double x, double y, double z, double wide, double high,
                          double deep) {
        return box(sides, u, v, x, y, z, wide, high, deep, 0);
    }

    /** How the game lays the six sides out: down and up in a first row, and west, north, east, south below. */
    private static double @NotNull [] unfolded(int side, double wide, double high, double deep) {
        double low = deep + high;
        return switch (side) {
            case 0 -> new double[] {deep, low, 0, deep};
            case 1 -> new double[] {deep + wide + deep, low, deep + wide, deep};
            case 2 -> new double[] {deep, 0, deep + wide, deep};
            case 3 -> new double[] {deep + wide, deep, deep + wide + wide, 0};
            case 4 -> new double[] {deep + wide, low, deep, deep};
            default -> new double[] {deep + wide + deep + wide, low, deep + wide + deep, deep};
        };
    }

    @NotNull BoxModel with(@NotNull BoxModel other) {
        List<Side> all = new ArrayList<>(this.sides);
        all.addAll(other.sides);
        return new BoxModel(this.pictureWide, this.pictureHigh, all);
    }

    @NotNull BoxModel moved(double x, double y, double z) {
        double[] by = {x, y, z};
        return each(corners -> {
            for (double[] corner : corners) {
                for (int i = 0; i < 3; i++) {
                    corner[i] += by[i];
                }
            }
        });
    }

    /** Turns it around the origin by so many degrees: around x first, then y, then z. */
    @NotNull BoxModel turned(double x, double y, double z) {
        double[] by = {x, y, z};
        return each(corners -> {
            for (int axis = 0; axis < 3; axis++) {
                if (by[axis] != 0) {
                    Geometry.rotate(corners, axis, by[axis], new double[3]);
                }
            }
        });
    }

    @NotNull BoxModel scaled(double by) {
        return each(corners -> {
            for (double[] corner : corners) {
                for (int i = 0; i < 3; i++) {
                    corner[i] *= by;
                }
            }
        });
    }

    /** The point in the middle between its outermost corners. */
    double @NotNull [] middle() {
        double[] middle = new double[3];
        for (int i = 0; i < 3; i++) {
            int axis = i;
            DoubleSummaryStatistics all = this.sides.stream().flatMap(side -> Arrays.stream(side.corners))
                    .mapToDouble(corner -> corner[axis]).summaryStatistics();
            middle[i] = (all.getMin() + all.getMax()) / 2;
        }
        return middle;
    }

    /** As seen in a mirror, with west and east swapped. */
    @NotNull BoxModel mirrored() {
        // The other way round, or the sides would look inwards
        List<Side> all = this.sides.stream().map(side -> new Side(reversed(side.corners), reversed(side.uv))).toList();
        return new BoxModel(this.pictureWide, this.pictureHigh, all).each(corners -> {
            for (double[] corner : corners) {
                corner[0] = -corner[0];
            }
        });
    }

    private static double @NotNull [][] reversed(double @NotNull [] @NotNull [] list) {
        return new double[][] {list[3], list[2], list[1], list[0]};
    }

    private @NotNull BoxModel each(@NotNull Move move) {
        List<Side> all = new ArrayList<>();
        for (Side side : this.sides) {
            double[][] corners = new double[4][];
            for (int i = 0; i < 4; i++) {
                corners[i] = side.corners[i].clone();
            }
            move.apply(corners);
            all.add(new Side(corners, side.uv));
        }
        return new BoxModel(this.pictureWide, this.pictureHigh, all);
    }

    /** Its faces for an item, still in sixteenths of a block. */
    @NotNull List<ItemFaces.Quad> quads(@NotNull String picture, int paint) {
        return each(corners -> { }).sides.stream().map(side -> new ItemFaces.Quad(side.corners, side.uv, picture, paint == Pictures.UNPAINTED ? 0xffffff : paint)).toList();
    }

    /** Its faces in this picture. */
    @NotNull List<Face> faces(@NotNull ShapeTable table, @NotNull String picture, int paint) {
        ShapeTable.Skin skin = new ShapeTable.Skin(picture, new Tints.Tint(0, paint), 0, ShapeTable.OWN_SIDE);
        List<Face> faces = new ArrayList<>();
        for (Side side : this.sides) {
            faces.addAll(table.faces(side.corners, side.uv, skin));
        }
        return faces;
    }
}
