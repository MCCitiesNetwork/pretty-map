package com.minecraftcitiesnetwork.prettymap.shape;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Many pictures of different sizes on one sheet. Each has a square of its own, whose sides are powers of two and which
 * lies at a multiple of its size. So they stay apart when the page shrinks the sheet for things far away.
 */
final class Atlas {

    /** The page may shrink the sheet until such a square is one dot. */
    private static final int SMALLEST = 16;
    /** Finer pictures than this only cost memory. */
    private static final int LARGEST = 256;
    /** Every browser takes sheets as large as this. */
    private static final int WIDEST = 4096;
    /** Below this a dot does not count as seen. */
    private static final float SEEN = 100;
    /** Keeps places this far away from the edge of the picture, in dots, where the next one could shine through. */
    private static final double EDGE = .05;
    private static final int WHOLE = 65535;

    private final Map<String, Tile> tiles = new HashMap<>();
    private int wide = SMALLEST;
    private int high = SMALLEST;

    private record Tile(@NotNull Picture picture, int size, int x, int y) {
    }

    Atlas(@NotNull Map<String, Picture> pictures) {
        int most = most(pictures);
        List<String> names = new ArrayList<>(pictures.keySet());
        Map<String, Picture> fitting = new HashMap<>();
        for (String name : names) {
            fitting.put(name, fit(pictures.get(name), most));
        }
        names.sort(Comparator.comparing((String name) -> -size(fitting.get(name), most)).thenComparing(name -> name));
        int next = 0;
        for (String name : names) {
            int size = size(fitting.get(name), most);
            this.tiles.put(name, new Tile(fitting.get(name), size, spread(next) * SMALLEST, spread(next >> 1) * SMALLEST));
            next += size / SMALLEST * (size / SMALLEST);
        }
        while (this.wide / SMALLEST * (this.high / SMALLEST) < next) {
            if (this.wide == this.high) {
                this.wide *= 2;
            } else {
                this.high *= 2;
            }
        }
    }

    /** How large pictures may be, so that all fit. */
    private static int most(@NotNull Map<String, Picture> pictures) {
        int most = LARGEST;
        while (area(pictures, most) > (long) WIDEST * WIDEST) {
            most /= 2;
        }
        return most;
    }

    private static long area(@NotNull Map<String, Picture> pictures, int most) {
        return pictures.values().stream().mapToLong(picture -> (long) size(picture, most) * size(picture, most)).sum();
    }

    /** How long the sides of its square are. */
    private static int size(@NotNull Picture picture, int most) {
        int longest = Math.clamp(Math.max(picture.wide(), picture.high()), SMALLEST, most);
        return Integer.highestOneBit(longest * 2 - 1);
    }

    /** Squares lie in a line that winds over the sheet; every other bit of a place in it leads to the right. */
    private static int spread(int place) {
        int out = 0;
        for (int bit = 0; bit < 16; bit++) {
            out |= (place >> 2 * bit & 1) << bit;
        }
        return out;
    }

    private static @NotNull Picture fit(@NotNull Picture picture, int most) {
        int longest = Math.max(picture.wide(), picture.high());
        if (longest >= SMALLEST && longest <= most) {
            return picture;
        }
        // Tiny ones are made larger dot by dot. Whatever is no square becomes one, as its places are shares of it anyway
        int size = size(picture, most);
        return new Picture(size, size, Shrink.to(picture.dots(), picture.wide(), picture.high(), size, size));
    }

    int wide() {
        return this.wide;
    }

    int high() {
        return this.high;
    }

    int bytes() {
        return this.wide * this.high * 4;
    }

    /** Writes where one corner lies on the sheet, as two shares of its width and height. */
    void writePlace(@NotNull String name, double @NotNull [] @NotNull [] uv, int corner, @NotNull ByteBuffer out) {
        Tile tile = this.tiles.get(name);
        int[] sheet = {this.wide, this.high};
        int[] from = {tile.x, tile.y};
        int[] size = {tile.picture.wide(), tile.picture.high()};
        for (int i = 0; i < 2; i++) {
            double middle = (uv[0][i] + uv[2][i]) / 2;
            double place = uv[corner][i] / 16 * size[i];
            place = Math.clamp(place - Math.signum(uv[corner][i] - middle) * EDGE, EDGE, size[i] - EDGE);
            out.putShort((short) Math.round((from[i] + place) / sheet[i] * WHOLE));
        }
    }

    void write(@NotNull ByteBuffer out) {
        int start = out.position();
        for (Tile tile : this.tiles.values()) {
            float[][] dots = tile.picture.dots();
            int[] mean = mean(dots);
            for (int y = 0; y < tile.size; y++) {
                for (int x = 0; x < tile.size; x++) {
                    int to = start + ((tile.y + y) * this.wide + tile.x + x) * 4;
                    boolean isInside = x < tile.picture.wide() && y < tile.picture.high();
                    int from = y * tile.picture.wide() + x;
                    float alpha = isInside ? dots[3][from] : 0;
                    for (int c = 0; c < 3; c++) {
                        // Empty dots take the mean colour, or dark seams would show from afar
                        out.put(to + c, (byte) (alpha < 5 ? mean[c] : Math.clamp(Math.round(dots[c][from]), 0, 255)));
                    }
                    out.put(to + 3, (byte) Math.clamp(Math.round(alpha), 0, 255));
                }
            }
        }
        out.position(start + bytes());
    }

    private static int @NotNull [] mean(float @NotNull [] @NotNull [] dots) {
        double[] sum = new double[3];
        int count = 0;
        for (int i = 0; i < dots[3].length; i++) {
            if (dots[3][i] > SEEN) {
                for (int c = 0; c < 3; c++) {
                    sum[c] += dots[c][i];
                }
                count++;
            }
        }
        int[] mean = new int[3];
        for (int c = 0; c < 3 && count > 0; c++) {
            mean[c] = (int) (sum[c] / count);
        }
        return mean;
    }
}
