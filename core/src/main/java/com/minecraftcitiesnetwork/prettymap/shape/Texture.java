package com.minecraftcitiesnetwork.prettymap.shape;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;

/**
 * A picture that fits into 16 x 16 dots, and what has to be known about it.
 *
 * @param dots  red, green, blue and alpha of each dot
 * @param solid whether nothing shines through anywhere
 * @param clear whether something shines through half, as with glass
 * @param mean  the mean red, green and blue of the dots that can be seen
 */
record Texture(int wide, int high, byte @NotNull [] dots, boolean solid, boolean clear, int @NotNull [] mean) {

    static final int SIZE = 16;
    static final int BYTES = SIZE * SIZE * 4;
    static final Texture EMPTY = new Texture(SIZE, SIZE, new byte[BYTES], false, false, new int[3]);
    /** Between those, something shines through half. */
    private static final int BARELY = 25;
    private static final int NEARLY_ALL = 230;
    /** From here on a dot can be seen. */
    private static final int SEEN = 100;

    /** Brings the picture to this size. */
    static @NotNull Texture of(@NotNull Picture picture, int wide, int high) {
        boolean clear = false;
        for (float alpha : picture.dots()[3]) {
            clear |= alpha > BARELY && alpha < NEARLY_ALL;
        }
        if (picture.wide() == wide && picture.high() == high) {
            return of(picture.dots(), wide, high, clear);
        }
        float[][] dots = Shrink.to(picture.dots(), picture.wide(), picture.high(), wide, high);
        if (!clear) {
            // Shrinking mixes full and empty dots at every edge, which is no glass
            for (int i = 0; i < dots[3].length; i++) {
                dots[3][i] = dots[3][i] > SEEN ? 255 : 0;
            }
        }
        return of(dots, wide, high, clear);
    }

    /** @param moves whether it holds many steps one below the other */
    static @NotNull Picture picture(byte @NotNull [] png, boolean moves) throws IOException {
        // Straight from memory: ImageIO would otherwise write each picture to disk first
        ImageIO.setUseCache(false);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null) {
            throw new IOException("not a picture");
        }
        int width = image.getWidth();
        // Pictures that move hold all their steps one below the other; the first will do
        int height = moves ? Math.min(width, image.getHeight()) : image.getHeight();
        return new Picture(width, height, colours(image, width, height));
    }

    private static @NotNull Texture of(float @NotNull [][] rgba, int wide, int high, boolean clear) {
        byte[] dots = new byte[wide * high * 4];
        int lowest = 255;
        long[] sum = new long[3];
        int count = 0;
        for (int i = 0; i < wide * high; i++) {
            for (int c = 0; c < 4; c++) {
                dots[i * 4 + c] = (byte) Math.round(Math.min(255, Math.max(0, rgba[c][i])));
            }
            int alpha = dots[i * 4 + 3] & 255;
            lowest = Math.min(lowest, alpha);
            if (alpha > SEEN) {
                for (int c = 0; c < 3; c++) {
                    sum[c] += dots[i * 4 + c] & 255;
                }
                count++;
            }
        }
        int[] mean = new int[3];
        if (count > 0) {
            // Empty dots take the mean colour, or dark seams would show from afar
            for (int c = 0; c < 3; c++) {
                mean[c] = (int) (sum[c] / count);
                for (int i = 0; i < wide * high; i++) {
                    if ((dots[i * 4 + 3] & 255) < 5) {
                        dots[i * 4 + c] = (byte) mean[c];
                    }
                }
            }
        }
        return new Texture(wide, high, dots, lowest == 255, clear, mean);
    }

    /** A picture that is not there does not count: something is missing then, and stays where it belongs. */
    boolean showsNothing() {
        if (this == EMPTY) {
            return false;
        }
        for (int i = 3; i < this.dots.length; i += 4) {
            if (this.dots[i] != 0) {
                return false;
            }
        }
        return true;
    }

    /** How much of it one cannot see through, from 0 to 1. */
    double filled() {
        long sum = 0;
        for (int i = 3; i < this.dots.length; i += 4) {
            sum += this.dots[i] & 255;
        }
        return sum / 255. / (this.wide * this.high);
    }

    /** A layer full of this: its edges go on where it has no dots, or they would look frayed from afar. */
    byte @NotNull [] spread() {
        byte[] out = new byte[BYTES];
        for (int i = 0; i < BYTES; i++) {
            int x = Math.min(i / 4 % SIZE, this.wide - 1);
            int y = Math.min(i / 4 / SIZE, this.high - 1);
            out[i] = this.dots[(y * this.wide + x) * 4 + i % 4];
        }
        return out;
    }

    private static float @NotNull [][] colours(@NotNull BufferedImage image, int width, int height) {
        float[][] out = new float[4][width * height];
        // Java brightens grey pictures when asked for their colours, so those are read as they are stored
        boolean grey = image.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY;
        Raster raster = image.getRaster();
        float scale = 255f / ((1 << image.getColorModel().getComponentSize(0)) - 1);
        for (int i = 0; i < width * height; i++) {
            int x = i % width;
            int y = i / width;
            int argb = image.getRGB(x, y);
            out[3][i] = argb >>> 24;
            for (int c = 0; c < 3; c++) {
                out[c][i] = grey ? raster.getSample(x, y, 0) * scale : argb >> 16 - 8 * c & 255;
            }
        }
        return out;
    }
}
