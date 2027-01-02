package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import org.jetbrains.annotations.NotNull;

/**
 * The colours that a part of the map wears on top, west to east and then north to south. Each has five bits of red, green
 * and blue, plus 1; 0 is where there is nothing. Keeps its memory, so use one per thread.
 */
public final class Picture {

    /** So many colours lie along each side. */
    public static final int WIDE = 128;
    public static final int SIZE = WIDE * WIDE;
    /** The first level of the files with pictures from afar. It has a colour for 2 x 2 blocks, and each one after it for twice that. */
    public static final int FIRST = 8;
    public static final int LAST = 11;
    /**
     * How much of what makes one of four colours different from their mean stays when they become one. With nothing of it
     * streets and trees blur into each other, and with all of it they are ragged.
     */
    private static final float KEPT = .5f;

    /** One more than the place of each colour in the list of colours; 0 for those that are not in it. */
    private final char[] placeOf = new char[1 << 16];
    private final char[] list = new char[SIZE];

    /** Writes a list of the colours, and for each spot its place in there: one byte, or two when there are many. */
    public @NotNull ByteBuffer write(char @NotNull [] colours) {
        char[] places = new char[colours.length];
        int count = 0;
        for (int i = 0; i < colours.length; i++) {
            char colour = colours[i];
            if (this.placeOf[colour] == 0) {
                this.list[count++] = colour;
                this.placeOf[colour] = (char) count;
            }
            places[i] = (char) (this.placeOf[colour] - 1);
        }
        boolean isLong = count > 256;
        byte[] out = new byte[2 + 2 * count + (isLong ? 2 : 1) * places.length];
        out[0] = (byte) count;
        out[1] = (byte) (count >> 8);
        for (int i = 0; i < count; i++) {
            out[2 + i] = (byte) this.list[i];
            out[2 + count + i] = (byte) (this.list[i] >> 8);
            this.placeOf[this.list[i]] = 0;
        }
        for (int i = 0, at = 2 + 2 * count; i < places.length; i++) {
            out[at + i] = (byte) places[i];
            if (isLong) {
                out[at + places.length + i] = (byte) (places[i] >> 8);
            }
        }
        return ByteBuffer.wrap(out);
    }

    /** Adds a quarter to a picture that is half as fine: every 2 x 2 colours of what {@link #write} made become one. */
    public static void halve(@NotNull ByteBuffer from, char @NotNull [] to, int quarter) {
        int count = from.get(0) & 255 | (from.get(1) & 255) << 8;
        int at = 2 + 2 * count;
        int[] four = new int[4];
        for (int i = 0; i < SIZE / 4; i++) {
            int x = i % (WIDE / 2);
            int z = i / (WIDE / 2);
            for (int k = 0; k < 4; k++) {
                int spot = at + (z * 2 + (k >> 1)) * WIDE + x * 2 + (k & 1);
                int place = from.get(spot) & 255 | (count > 256 ? (from.get(spot + SIZE) & 255) << 8 : 0);
                four[k] = from.get(2 + place) & 255 | (from.get(2 + count + place) & 255) << 8;
            }
            to[(z + (quarter >> 1) * WIDE / 2) * WIDE + x + (quarter & 1) * WIDE / 2] = mix(four, 1);
        }
    }

    /** One colour for four. @param light how light it is there; 1 leaves it as it is */
    static char mix(int @NotNull [] four, float light) {
        int first = -1;
        int count = 0;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int colour : four) {
            if (colour == 0) {
                continue;
            }
            int own = colour - 1;
            first = first < 0 ? own : first;
            red += own >> 10;
            green += own >> 5 & 31;
            blue += own & 31;
            count++;
        }
        return count == 0 ? 0 : (char) (1 + (part(red, count, first >> 10, light) << 10
                | part(green, count, first >> 5 & 31, light) << 5 | part(blue, count, first & 31, light)));
    }

    private static int part(int sum, int count, int first, float light) {
        float mean = (float) sum / count;
        return Math.min(31, Math.round((mean + KEPT * (first - mean)) * light));
    }
}
