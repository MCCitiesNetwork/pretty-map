package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A face, and the part of the picture it shows. The game has large pictures with all sides of a sign or a chest on them.
 * Shrunk as a whole they would be a blur, so each face gets only its own part.
 *
 * @param uv   where each corner lies on the picture, from 0 to 16
 * @param part null when it shows the picture as a whole, or as much of it as it covers of its block
 */
record Cut(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv, @Nullable Part part) {

    private static final int SIZE = Texture.SIZE;
    private static final double CLOSE = .01;

    /** In dots of the picture. */
    record Part(int x, int y, int wide, int high) {
    }

    /** Mostly one. A face that is up to two layers long is cut in two, so that it stays sharp. */
    static @NotNull List<Cut> of(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv,
                                 @NotNull Pictures.Size size) {
        if (size.wide() <= SIZE && size.high() <= SIZE || !isFromSheet(corners, uv)) {
            return List.of(new Cut(corners, uv, null));
        }
        Part part = part(uv, size);
        boolean isWide = part.wide > part.high;
        int longer = Math.max(part.wide, part.high);
        int shorter = Math.min(part.wide, part.high);
        // Seen along the picture: the face may stand on its side
        boolean isAlong = Math.abs(uv[2][isWide ? 0 : 1] - uv[1][isWide ? 0 : 1]) > CLOSE;
        double length = isAlong ? Geometry.distance(corners[1], corners[2]) : Geometry.distance(corners[1], corners[0]);
        if (longer <= SIZE || longer > 2 * SIZE || shorter > SIZE || fitting(longer) > length - CLOSE) {
            return List.of(new Cut(corners, uv, part));
        }
        int axis = isWide ? 0 : 1;
        double from = uv[1][axis];
        double to = uv[isAlong ? 2 : 0][axis];
        double middle = (isWide ? part.x + SIZE : part.y + SIZE) * 16. / (isWide ? size.wide() : size.high());
        double[][][] cornersOfHalves = Geometry.halves(corners, isAlong, (middle - from) / (to - from));
        double[][][] uvOfHalves = Geometry.halves(uv, isAlong, (middle - from) / (to - from));
        return List.of(new Cut(cornersOfHalves[0], uvOfHalves[0], part(uvOfHalves[0], size)),
                new Cut(cornersOfHalves[1], uvOfHalves[1], part(uvOfHalves[1], size)));
    }

    /** Pictures of whole blocks, in however many dots, cover as much of a block as they are large. */
    private static boolean isFromSheet(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv) {
        for (double[] place : uv) {
            if (Math.min(place[0], place[1]) < -CLOSE || Math.max(place[0], place[1]) > 16 + CLOSE) {
                return false;
            }
        }
        return Geometry.distance(uv[1], uv[2]) * Geometry.distance(uv[1], uv[0])
                < .9 * Geometry.distance(corners[1], corners[2]) * Geometry.distance(corners[1], corners[0]);
    }

    private static @NotNull Part part(double @NotNull [] @NotNull [] uv, @NotNull Pictures.Size size) {
        int x = first(uv, 0, size.wide());
        int y = first(uv, 1, size.high());
        return new Part(x, y, Math.max(1, end(uv, 0, size.wide()) - x), Math.max(1, end(uv, 1, size.high()) - y));
    }

    private static int first(double @NotNull [] @NotNull [] uv, int axis, int dots) {
        int first = (int) Math.floor(Math.min(uv[0][axis], uv[2][axis]) * dots / 16 + CLOSE);
        return Math.clamp(first, 0, dots - 1);
    }

    private static int end(double @NotNull [] @NotNull [] uv, int axis, int dots) {
        return Math.min(dots, (int) Math.ceil(Math.max(uv[0][axis], uv[2][axis]) * dots / 16 - CLOSE));
    }

    /** How many dots are left of so many when they have to fit into a layer. */
    static int fitting(int dots) {
        return Math.ceilDiv(dots, Math.ceilDiv(dots, SIZE));
    }

    /** Where each corner lies on the layer that the part went into, from 0 to 16. */
    double @NotNull [][] uvOn(@NotNull Pictures.Spot spot, @NotNull Pictures.Size size) {
        if (this.part == null) {
            return this.uv;
        }
        double[][] out = new double[4][];
        for (int i = 0; i < 4; i++) {
            out[i] = new double[] {
                    spot.x() + (this.uv[i][0] * size.wide() / 16 - this.part.x) * spot.texture().wide() / this.part.wide,
                    spot.y() + (this.uv[i][1] * size.high() / 16 - this.part.y) * spot.texture().high() / this.part.high};
        }
        return out;
    }
}
