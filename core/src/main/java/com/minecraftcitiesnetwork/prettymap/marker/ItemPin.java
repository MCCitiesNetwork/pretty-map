package com.minecraftcitiesnetwork.prettymap.marker;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.jetbrains.annotations.NotNull;

/** Puts the picture of an item on a pin, as a block alone could not be told from the map behind it. */
final class ItemPin {

    /** How large the picture of the item has to be. */
    static final int ITEM = 64;

    private static final int WIDE = 96;
    private static final int HIGH = 116;
    /** So many places of each dot are looked up, in a row and in a column. */
    private static final int FINE = 4;
    /** The plate is a square with round corners. */
    private static final double MIDDLE_X = WIDE / 2.;
    private static final double MIDDLE_Y = 60;
    private static final double HALF = 46;
    private static final double ROUND = 15;
    private static final double TIP = HIGH - 1;
    private static final double TIP_HALF = 13;
    /** From the edge inwards: a white line, a dark one, the colour, and the plate. */
    private static final double WHITE_LINE = 3;
    private static final double DARK_LINE = 6;
    private static final double RING = 12;
    private static final int WHITE = 0xffffff;
    private static final int DARK = 0x1f2933;
    private static final int PLATE = 0xdfe5ea;
    /** The points of a crown, from its lower left corner on. */
    private static final double[][] CROWN = {{29, 23}, {26, 10}, {38, 16}, {48, 7}, {58, 16}, {70, 10}, {67, 23}};

    private ItemPin() {
    }

    /**
     * A PNG file.
     *
     * @param item alpha, red, green and blue of {@link #ITEM} times as many dots
     * @param pin  what {@link #empty} gave
     */
    static byte @NotNull [] png(int @NotNull [] item, int @NotNull [] pin) throws IOException {
        BufferedImage picture = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_ARGB);
        int[] dots = new int[WIDE * HIGH];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = over(item, i % WIDE, i / WIDE, pin[i]);
        }
        picture.getRaster().setDataElements(0, 0, WIDE, HIGH, dots);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            ImageIO.write(picture, "png", stream);
        }
        return out.toByteArray();
    }

    /**
     * A pin without an item. Slow to make, and the same for all items.
     *
     * @param colour   of the ring around the item
     * @param hasCrown whether a crown stands on it
     */
    static int @NotNull [] empty(int colour, boolean hasCrown) {
        int[] dots = new int[WIDE * HIGH];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = pin(i % WIDE, i / WIDE, colour, hasCrown);
        }
        return dots;
    }

    private static int pin(int x, int y, int colour, boolean hasCrown) {
        double[] sum = new double[3];
        int seen = 0;
        for (int k = 0; k < FINE * FINE; k++) {
            double atX = x + (k % FINE + .5) / FINE;
            double atY = y + (k / FINE + .5) / FINE;
            double deep = Math.max(plate(atX, atY), tip(atX, atY));
            int own = deep < 0 ? -1 : deep < WHITE_LINE ? WHITE : deep < DARK_LINE ? DARK : deep < RING ? colour : PLATE;
            if (hasCrown) {
                double crown = crown(atX, atY);
                own = crown > 0 ? colour : crown > -DARK_LINE + WHITE_LINE ? DARK : crown > -DARK_LINE && own < 0 ? WHITE : own;
            }
            if (own >= 0) {
                seen++;
                for (int c = 0; c < 3; c++) {
                    sum[c] += own >> 16 - 8 * c & 255;
                }
            }
        }
        int dot = Math.round(seen * 255f / (FINE * FINE)) << 24;
        for (int c = 0; c < 3 && seen > 0; c++) {
            dot |= (int) Math.round(sum[c] / seen) << 16 - 8 * c;
        }
        return dot;
    }

    /** How deep a place lies inside the plate. Less than 0 outside. */
    private static double plate(double x, double y) {
        double right = Math.abs(x - MIDDLE_X) - HALF + ROUND;
        double down = Math.abs(y - MIDDLE_Y) - HALF + ROUND;
        return ROUND - Math.hypot(Math.max(0, right), Math.max(0, down)) - Math.min(0, Math.max(right, down));
    }

    /** The same for the tip below it. */
    private static double tip(double x, double y) {
        double high = TIP - MIDDLE_Y - HALF + DARK_LINE;
        double inside = (TIP - y) * TIP_HALF / high - Math.abs(x - MIDDLE_X);
        return y < MIDDLE_Y + HALF - RING ? -1 : Math.min(DARK_LINE - 1e-3, inside * high / Math.hypot(high, TIP_HALF));
    }

    /** The same for the crown. */
    private static double crown(double x, double y) {
        double near = Double.MAX_VALUE;
        boolean isInside = false;
        for (int i = 0, j = CROWN.length - 1; i < CROWN.length; j = i++) {
            double[] a = CROWN[i];
            double[] b = CROWN[j];
            double dx = b[0] - a[0];
            double dy = b[1] - a[1];
            double along = Math.clamp(((x - a[0]) * dx + (y - a[1]) * dy) / (dx * dx + dy * dy), 0, 1);
            near = Math.min(near, Math.hypot(x - a[0] - along * dx, y - a[1] - along * dy));
            isInside ^= a[1] > y != b[1] > y && x < dx * (y - a[1]) / dy + a[0];
        }
        return isInside ? near : -near;
    }

    private static int over(int @NotNull [] item, int x, int y, int below) {
        int column = x - (WIDE - ITEM) / 2;
        int row = y - (int) MIDDLE_Y + ITEM / 2;
        if (column < 0 || column >= ITEM || row < 0 || row >= ITEM) {
            return below;
        }
        int own = item[row * ITEM + column];
        int alpha = own >>> 24;
        int dot = 255 << 24;
        for (int shift = 16; shift >= 0; shift -= 8) {
            dot |= ((own >> shift & 255) * alpha + (below >> shift & 255) * (255 - alpha)) / 255 << shift;
        }
        return dot;
    }
}
