package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/**
 * Corners of faces, in sixteenths of a block. They go upper left, lower left, lower right, upper right, as seen from
 * outside. Sides are 0 west, 1 east, 2 down, 3 up, 4 north, 5 south.
 */
final class Geometry {

    private Geometry() {
    }

    static double @NotNull [][] corners(int side, double @NotNull [] a, double @NotNull [] b) {
        return switch (side) {
            case 0 -> new double[][] {{a[0], b[1], a[2]}, {a[0], a[1], a[2]}, {a[0], a[1], b[2]}, {a[0], b[1], b[2]}};
            case 1 -> new double[][] {{b[0], b[1], b[2]}, {b[0], a[1], b[2]}, {b[0], a[1], a[2]}, {b[0], b[1], a[2]}};
            case 2 -> new double[][] {{a[0], a[1], b[2]}, {a[0], a[1], a[2]}, {b[0], a[1], a[2]}, {b[0], a[1], b[2]}};
            case 3 -> new double[][] {{a[0], b[1], a[2]}, {a[0], b[1], b[2]}, {b[0], b[1], b[2]}, {b[0], b[1], a[2]}};
            case 4 -> new double[][] {{b[0], b[1], a[2]}, {b[0], a[1], a[2]}, {a[0], a[1], a[2]}, {a[0], b[1], a[2]}};
            default -> new double[][] {{a[0], b[1], b[2]}, {a[0], a[1], b[2]}, {b[0], a[1], b[2]}, {b[0], b[1], b[2]}};
        };
    }

    /** The part of the texture that belongs on a face when the model does not say. */
    static double @NotNull [] defaultUv(int side, double @NotNull [] a, double @NotNull [] b) {
        return switch (side) {
            case 0 -> new double[] {a[2], 16 - b[1], b[2], 16 - a[1]};
            case 1 -> new double[] {16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]};
            case 2 -> new double[] {a[0], 16 - b[2], b[0], 16 - a[2]};
            case 3 -> new double[] {a[0], a[2], b[0], b[2]};
            case 4 -> new double[] {16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]};
            default -> new double[] {a[0], 16 - b[1], b[0], 16 - a[1]};
        };
    }

    /** One place in the texture for each corner. */
    static double @NotNull [][] uv(double @NotNull [] box, int quarterTurns) {
        double[][] uv = {{box[0], box[1]}, {box[0], box[3]}, {box[2], box[3]}, {box[2], box[1]}};
        double[][] out = new double[4][];
        for (int i = 0; i < 4; i++) {
            out[i] = uv[Math.floorMod(i + quarterTurns, 4)];
        }
        return out;
    }

    /** Where a corner lies on the texture when that stays upright however the block is turned. */
    static double @NotNull [] lockedUv(int side, double @NotNull [] p) {
        return switch (side) {
            case 0 -> new double[] {p[2], 16 - p[1]};
            case 1 -> new double[] {16 - p[2], 16 - p[1]};
            case 2 -> new double[] {p[0], 16 - p[2]};
            case 3 -> new double[] {p[0], p[2]};
            case 4 -> new double[] {16 - p[0], 16 - p[1]};
            default -> new double[] {p[0], 16 - p[1]};
        };
    }

    static double distance(double @NotNull [] a, double @NotNull [] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += (a[i] - b[i]) * (a[i] - b[i]);
        }
        return Math.sqrt(sum);
    }

    /**
     * Cuts a face in two, with corners in the order above. Works for places on a texture as well.
     *
     * @param along whether to go from left to right, and not from the bottom up
     * @param at    how far, from 0 to 1
     */
    static double @NotNull [][][] halves(double @NotNull [] @NotNull [] face, boolean along, double at) {
        if (along) {
            double[] low = between(face[1], face[2], at);
            double[] high = between(face[0], face[3], at);
            return new double[][][] {{face[0], face[1], low, high}, {high, low, face[2], face[3]}};
        }
        double[] left = between(face[1], face[0], at);
        double[] right = between(face[2], face[3], at);
        return new double[][][] {{left, face[1], face[2], right}, {face[0], left, right, face[3]}};
    }

    private static double @NotNull [] between(double @NotNull [] from, double @NotNull [] to, double at) {
        double[] out = new double[from.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = from[i] + (to[i] - from[i]) * at;
        }
        return out;
    }

    static void rotate(double @NotNull [] @NotNull [] corners, int axis, double degrees, double @NotNull [] origin) {
        double cos = Math.cos(degrees * Math.PI / 180);
        double sin = Math.sin(degrees * Math.PI / 180);
        int i = (axis + 1) % 3;
        int j = (axis + 2) % 3;
        for (double[] p : corners) {
            double a = p[i] - origin[i];
            double b = p[j] - origin[j];
            p[i] = a * cos - b * sin + origin[i];
            p[j] = a * sin + b * cos + origin[j];
        }
    }

    static void stretch(double @NotNull [] @NotNull [] corners, int exceptAxis, double by, double @NotNull [] origin) {
        for (double[] p : corners) {
            for (int k = 0; k < 3; k++) {
                if (k != exceptAxis) {
                    p[k] = (p[k] - origin[k]) * by + origin[k];
                }
            }
        }
    }
}
