package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/**
 * A texture as large as it is in the resource pack.
 *
 * @param dots red, green, blue and alpha of each dot, from 0 to 255 in one list each
 */
record Picture(int wide, int high, float @NotNull [][] dots) {

    @NotNull Picture part(@NotNull Cut.Part part) {
        float[][] out = new float[4][part.wide() * part.high()];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < part.high(); row++) {
                System.arraycopy(this.dots[c], (part.y() + row) * this.wide + part.x(), out[c], row * part.wide(), part.wide());
            }
        }
        return new Picture(part.wide(), part.high(), out);
    }

    /** The picture as if it were seen through glass of this colour. */
    @NotNull Picture painted(int colour) {
        if (colour == Pictures.UNPAINTED) {
            return this;
        }
        float[][] out = new float[4][];
        out[3] = this.dots[3];
        for (int c = 0; c < 3; c++) {
            float share = (colour >> 16 - 8 * c & 255) / 255f;
            out[c] = this.dots[c].clone();
            for (int i = 0; i < out[c].length; i++) {
                out[c][i] *= share;
            }
        }
        return new Picture(this.wide, this.high, out);
    }
}
