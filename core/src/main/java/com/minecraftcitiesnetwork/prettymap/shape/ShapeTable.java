package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** All different faces, each kept once, and their pictures. Numbers never change; new ones go to the end. */
final class ShapeTable {

    private static final int MOST = 65535;
    static final int NUMBERS = 19;
    static final int OWN_SIDE = -1;
    private static final int TINT_AT = 16;
    private static final int OVER = 1;
    private static final int GLASS = 2;
    private static final int SOLID = 4;

    private final Pictures pictures;
    private final List<double[]> quads = new ArrayList<>();
    private final Map<Quad, Integer> quadNumbers = new HashMap<>();

    /** So that equal numbers find each other in a map, without an object for every number. */
    private record Quad(double @NotNull [] numbers) {

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Quad quad && Arrays.equals(this.numbers, quad.numbers);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(this.numbers);
        }
    }

    ShapeTable(@NotNull Assets assets) {
        this.pictures = new Pictures(assets);
    }

    /**
     * What a face wears.
     *
     * @param lift    how far it lies above its place, for a layer over another one
     * @param shading the side its shade is taken from, or {@link #OWN_SIDE}
     */
    record Skin(@NotNull String picture, @NotNull Tints.Tint tint, double lift, int shading) {
    }

    /**
     * Mostly one, and none when the face has no width or no height, or shows nothing.
     *
     * @param uv null when the picture stays upright however the block is turned
     */
    @NotNull List<Face> faces(double @NotNull [] @NotNull [] corners, double @NotNull [] @Nullable [] uv, @NotNull Skin skin) {
        double[] along = minus(corners[2], corners[1]);
        double[] up = minus(corners[0], corners[1]);
        double[] normal = {along[1] * up[2] - along[2] * up[1], along[2] * up[0] - along[0] * up[2],
                along[0] * up[1] - along[1] * up[0]};
        int axis = 0;
        for (int i = 1; i < 3; i++) {
            axis = Math.abs(normal[i]) > Math.abs(normal[axis]) ? i : axis;
        }
        if (Math.abs(normal[axis]) <= 1e-3) {
            return List.of();
        }
        int side = axis * 2 + (normal[axis] > 0 ? 1 : 0);
        double[][] places = uv;
        if (places == null) {
            places = new double[4][];
            for (int i = 0; i < 4; i++) {
                places[i] = Geometry.lockedUv(side, corners[i]);
            }
        }
        Pictures.Size size = this.pictures.size(skin.picture);
        List<Cut> cuts = this.pictures.hasRoomForParts() ? Cut.of(corners, places, size)
                : List.of(new Cut(corners, places, null));
        List<Face> faces = new ArrayList<>();
        for (Cut cut : cuts) {
            int texture = this.pictures.number(skin.picture, skin.tint.paint(), cut.part());
            if (!picture(texture).showsNothing()) {
                faces.add(face(cut.corners(), cut.uvOn(this.pictures.spot(texture), size), normal, side, texture, skin));
            }
        }
        return faces;
    }

    /** Where the corners lie on a texture that stays upright however the face was turned. */
    static double @NotNull [] @NotNull [] lockedUv(double @NotNull [] @NotNull [] corners) {
        double[] along = minus(corners[2], corners[1]);
        double[] up = minus(corners[0], corners[1]);
        double[] normal = {along[1] * up[2] - along[2] * up[1], along[2] * up[0] - along[0] * up[2], along[0] * up[1] - along[1] * up[0]};
        int axis = 0;
        for (int i = 1; i < 3; i++) {
            axis = Math.abs(normal[i]) > Math.abs(normal[axis]) ? i : axis;
        }
        double[][] places = new double[4][];
        for (int i = 0; i < 4; i++) {
            places[i] = Geometry.lockedUv(axis * 2 + (normal[axis] > 0 ? 1 : 0), corners[i]);
        }
        return places;
    }

    private @NotNull Face face(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] places,
                               double @NotNull [] normal, int side, int texture, @NotNull Skin skin) {
        double[] corner = corners[1];
        double[] along = minus(corners[2], corner);
        double[] up = minus(corners[0], corner);
        double length = Geometry.distance(normal, new double[3]);
        int axis = side >> 1;
        boolean flush = Math.abs(corner[axis] - ((side & 1) == 1 ? 16 : 0)) < .01 && Math.abs(along[axis]) < .01
                && Math.abs(up[axis]) < .01;
        boolean cube = flush;
        double[] quad = new double[NUMBERS];
        int at = 0;
        for (int i = 0; i < 3; i++) {
            quad[at++] = round((corner[i] + normal[i] / length * skin.lift) / 16);
            cube &= isWhole(along[i]) && isWhole(up[i]);
        }
        for (double[] vector : new double[][] {along, up, places[1], places[2], places[0]}) {
            for (double value : vector) {
                quad[at++] = round(value / 16);
            }
        }
        quad[at++] = this.pictures.spot(texture).layer();
        quad[at++] = skin.tint.shade();
        quad[at++] = skin.shading == OWN_SIDE ? side : skin.shading;
        quad[at] = (skin.lift > 0 ? OVER : 0) | (skin.picture.contains("glass") ? GLASS : 0)
                | (picture(texture).solid() ? SOLID : 0);
        return new Face(number(quad), side, flush, cube, texture, skin.tint.shade());
    }

    /** The same face in another shade. */
    @NotNull Face tinted(@NotNull Face face, int tint) {
        if (face.tint() == tint) {
            return face;
        }
        double[] quad = this.quads.get(face.quad()).clone();
        quad[TINT_AT] = tint;
        return new Face(number(quad), face.side(), face.flush(), face.cube(), face.texture(), tint);
    }

    private int number(double @NotNull [] quad) {
        Integer known = this.quadNumbers.get(new Quad(quad));
        if (known != null) {
            return known;
        }
        if (this.quads.size() >= MOST) {
            throw new IllegalStateException("The resource packs have more than " + MOST + " different faces");
        }
        this.quads.add(quad);
        this.quadNumbers.put(new Quad(quad), this.quads.size() - 1);
        return this.quads.size() - 1;
    }

    /** @param number what a face has as its {@code texture} */
    @NotNull Texture picture(int number) {
        return this.pictures.spot(number).texture();
    }

    /** Whether a face shows glass, whose windows the page closes from afar. */
    boolean isGlass(@NotNull Face face) {
        return ((int) this.quads.get(face.quad())[NUMBERS - 1] & GLASS) != 0;
    }

    /** In sixteenths of a block, squared. */
    double area(@NotNull Face face) {
        double[] quad = this.quads.get(face.quad());
        return 256 * Math.sqrt(quad[3] * quad[3] + quad[4] * quad[4] + quad[5] * quad[5])
                * Math.sqrt(quad[6] * quad[6] + quad[7] * quad[7] + quad[8] * quad[8]);
    }

    /** How much of the ground below them these faces hide, from 0 to 1: the room they take up, as far as it is filled. */
    double hides(@NotNull List<Face> faces) {
        double[] low = {1, 1};
        double[] high = {0, 0};
        double area = 0;
        double filled = 0;
        for (Face face : faces) {
            double[] quad = this.quads.get(face.quad());
            for (int i = 0; i < 2; i++) {
                double corner = quad[i * 2];
                double along = quad[3 + i * 2];
                double up = quad[6 + i * 2];
                low[i] = Math.min(low[i], corner + Math.min(0, along) + Math.min(0, up));
                high[i] = Math.max(high[i], corner + Math.max(0, along) + Math.max(0, up));
            }
            double own = area(face);
            area += own;
            filled += own * picture(face.texture()).filled();
        }
        return area == 0 ? 0 : Math.min(1, (high[0] - low[0]) * (high[1] - low[1])) * filled / area;
    }

    @NotNull List<double[]> quads() {
        return this.quads;
    }

    byte @NotNull [] pictures() {
        return this.pictures.content();
    }

    private static boolean isWhole(double value) {
        return Math.abs(value) < .01 || Math.abs(value) > 15.99 && Math.abs(value) < 16.01;
    }

    private static double round(double value) {
        // Adding zero turns -0 into 0, which would otherwise count as another number
        return Math.floor(value * 1000 + .5) / 1000 + 0.0;
    }

    private static double @NotNull [] minus(double @NotNull [] a, double @NotNull [] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }
}
