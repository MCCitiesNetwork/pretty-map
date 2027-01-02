package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The colour of the highest block of every column of a patch, and what shades it. Whatever is not made of real blocks wears
 * it on top, so that streets and roofs look as sharp from afar as if it were.
 */
final class Skin {

    /** Beside the patch so many more columns on each side, as what stands there shades its edge. */
    private static final int MORE = 2;
    private static final int ALL = Patch.SIZE + 2 * MORE;
    /** Added to the layer of a top that lies flat on its place, and of what is solid: only there are corners in the shade. */
    static final int SHARP = 1 << 15;
    /** How light a corner still is that is closed on both sides, and a top that sees none of the sky, as in shaders.js. */
    private static final float DARKEST = .55f;
    private static final float WITHOUT_SKY = .45f;
    /** The page looks at the column itself, which counts twice, and at one on each side. */
    private static final int LOOKS = 6;

    /** Column by column, west to east and then north to south, as in a {@link Picture}. */
    private final char[] colours = new char[Patch.SIZE * Patch.SIZE];
    private final char[] tops = new char[ALL * ALL];
    private final char[] shades = new char[ALL * ALL];
    private final char[] part = new char[Picture.SIZE];
    private final char[] afar = new char[Picture.SIZE];
    private Bounds changed = new Bounds();

    /**
     * @param x      and z count from the first column of the patch. Whatever lies too far outside is left out
     * @param colour of the highest block, or 0 when there is none
     * @param top    the layer in which light falls on it, perhaps with SHARP, or 0 when nothing shades it, as with water
     * @param shade  one more than the layer of the highest block that shades others, perhaps with SHARP, or 0 when there is none
     */
    void put(int x, int z, int colour, int top, int shade) {
        if (x < -MORE || z < -MORE || x >= Patch.SIZE + MORE || z >= Patch.SIZE + MORE) {
            return;
        }
        int at = (z + MORE) * ALL + x + MORE;
        if (this.tops[at] != top || this.shades[at] != shade) {
            this.tops[at] = (char) top;
            this.shades[at] = (char) shade;
            // Also beside the patch, as its edge is lighter or darker then
            this.changed.add(Math.clamp(x, 0, Patch.SIZE - 1), Math.clamp(z, 0, Patch.SIZE - 1));
        }
        if (x >= 0 && z >= 0 && x < Patch.SIZE && z < Patch.SIZE && this.colours[z * Patch.SIZE + x] != colour) {
            this.colours[z * Patch.SIZE + x] = (char) colour;
            this.changed.add(x, z);
        }
    }

    /**
     * The box around all columns that have another colour, or are shaded in another way, than when this was asked before. What
     * changed beside the patch counts for the column at its edge. Null: nothing did, and the picture from afar stays the same.
     */
    @Nullable Box takeChanged() {
        Bounds last = this.changed;
        this.changed = new Bounds();
        return last.isEmpty() ? null : last.box();
    }

    /**
     * What a piece of level 1 wears: a colour for every block. Only good until the next call.
     *
     * @param x and z say which piece of the patch it is
     */
    char @NotNull [] of(int x, int z) {
        for (int row = 0; row < Picture.WIDE; row++) {
            System.arraycopy(this.colours, (z * Picture.WIDE + row) * Patch.SIZE + x * Picture.WIDE, this.part,
                    row * Picture.WIDE, Picture.WIDE);
        }
        return this.part;
    }

    /**
     * The whole patch from afar, with a colour for every 2 x 2 blocks, or null when it is empty. Unlike the colours of single
     * blocks they are as dark as the shade there makes them. Only good until the next call.
     *
     * @param changed what {@link #takeChanged} gave, each time it did. Only there, and where that casts shade, it is worked out again
     */
    char @Nullable [] fromAfar(@Nullable Box changed) {
        if (changed != null) {
            Box box = changed.grow(MORE).in(new Box(0, 0, Patch.SIZE, Patch.SIZE));
            int[] four = new int[4];
            for (int z = box.z() / 2; z < Math.ceilDiv(box.z() + box.deep(), 2); z++) {
                for (int x = box.x() / 2; x < Math.ceilDiv(box.x() + box.wide(), 2); x++) {
                    float light = 0;
                    for (int k = 0; k < 4; k++) {
                        four[k] = this.colours[(z * 2 + (k >> 1)) * Patch.SIZE + x * 2 + (k & 1)];
                        light += light(x * 2 + (k & 1), z * 2 + (k >> 1)) / 4;
                    }
                    this.afar[z * Picture.WIDE + x] = Picture.mix(four, light);
                }
            }
        }
        for (char colour : this.afar) {
            if (colour != 0) {
                return this.afar;
            }
        }
        return null;
    }

    /** How light a top is, as the page works it out for the faces of real blocks. */
    private float light(int x, int z) {
        int at = (z + MORE) * ALL + x + MORE;
        int top = this.tops[at] & SHARP - 1;
        if (top == 0) {
            return 1;
        }
        int sky = LOOKS - shadesSky(at - MORE, top) - shadesSky(at + MORE, top) - shadesSky(at - MORE * ALL, top)
                - shadesSky(at + MORE * ALL, top);
        float light = WITHOUT_SKY + (1 - WITHOUT_SKY) * sky / LOOKS;
        if (this.tops[at] < SHARP) {
            return light;
        }
        int west = shadesCorner(at - 1, top);
        int east = shadesCorner(at + 1, top);
        int north = shadesCorner(at - ALL, top);
        int south = shadesCorner(at + ALL, top);
        // Each of the four corners has three neighbours, and is as dark with both sides closed as with all of them
        int closed = 2 * (west + east + north + south)
                + Math.max(west & north, shadesCorner(at - ALL - 1, top)) + Math.max(east & north, shadesCorner(at - ALL + 1, top))
                + Math.max(west & south, shadesCorner(at + ALL - 1, top)) + Math.max(east & south, shadesCorner(at + ALL + 1, top));
        return light * (1 - (1 - DARKEST) * closed / 12);
    }

    private int shadesSky(int at, int top) {
        return (this.shades[at] & SHARP - 1) > top ? 1 : 0;
    }

    private int shadesCorner(int at, int top) {
        return this.shades[at] - SHARP > top ? 1 : 0;
    }

    static int bytes() {
        return (Patch.SIZE * Patch.SIZE + 2 * ALL * ALL + 2 * Picture.SIZE) * 2;
    }
}
