package com.minecraftcitiesnetwork.prettymap.preview;

import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Draws a place from straight above with a pin on it, out of the pictures that the map wears from afar. Nothing goes to the disk. */
final class PlacePicture {

    /** The size that chats show largest. */
    static final int WIDTH = 1200;
    static final int HEIGHT = 630;

    /** How the pin looks: how far its middle is above its tip, how large it is, and its edge and hole. All in dots. */
    private static final float PIN_HIGH = 48;
    private static final float PIN_ROUND = 26;
    private static final float PIN_EDGE = 5;
    private static final float PIN_HOLE = 9;
    private static final int PIN_COLOUR = colour(28, 125, 214);
    private static final int WHITE = colour(255, 255, 255);

    /** Where the files of a world come from. */
    @FunctionalInterface
    interface Files {

        @Nullable MapFile read(int level, int x, int z) throws IOException;
    }

    /**
     * How a picture is made.
     *
     * @param level  the level of the files it is made of
     * @param blocks how many blocks one colour of those stands for, along each side
     * @param dots   how many dots of the picture each colour gets, along each side
     */
    record Scale(int level, int blocks, int dots) {

        private static final Scale[] ALL = {new Scale(1, 1, 4), new Scale(1, 1, 2), new Scale(1, 1, 1), new Scale(8, 2, 1),
            new Scale(9, 4, 1), new Scale(10, 8, 1), new Scale(11, 16, 1)};

        /** The one that comes closest to showing so many blocks from top to bottom. */
        static @NotNull Scale of(double blocksHigh) {
            Scale best = ALL[0];
            for (Scale scale : ALL) {
                if (scale.distanceTo(blocksHigh) < best.distanceTo(blocksHigh)) {
                    best = scale;
                }
            }
            return best;
        }

        private double distanceTo(double blocksHigh) {
            return Math.abs(Math.log(blocksHigh * this.dots / (HEIGHT * this.blocks)));
        }

        /** Whether it is made of plain squares, which pack best as they are. */
        boolean isOfSquares() {
            return this.dots > 1;
        }
    }

    private PlacePicture() {
    }

    /** The colours of all dots, with five bits each of red, green and blue. One file after the other, so that little is in memory. */
    static char @NotNull [] draw(@NotNull Files files, @NotNull WorldKind kind, @NotNull LinkPreviews.Colours colours, int x, int z,
                                @NotNull Scale scale) throws IOException {
        char[] out = new char[WIDTH * HEIGHT];
        Arrays.fill(out, (char) colour(colours.sky(), switch (kind) {
            case LAND -> colour(169, 205, 234);
            case ROOFED -> colour(45, 14, 13);
            case FLOATING -> colour(16, 13, 25);
        }));
        char[] tile = new char[MapTile.WIDE * MapTile.WIDE];
        int west = Math.floorDiv(x, scale.blocks) - WIDTH / scale.dots / 2;
        int north = Math.floorDiv(z, scale.blocks) - HEIGHT / scale.dots / 2;
        int east = west + Math.ceilDiv(WIDTH, scale.dots);
        int south = north + Math.ceilDiv(HEIGHT, scale.dots);
        for (int tileZ = Math.floorDiv(north, MapTile.WIDE); tileZ * MapTile.WIDE < south; tileZ++) {
            for (int tileX = Math.floorDiv(west, MapTile.WIDE); tileX * MapTile.WIDE < east; tileX++) {
                MapFile file = files.read(scale.level, tileX, tileZ);
                if (file != null) {
                    MapTile.read(Pack.unzip(file.packed()), scale.level, tile);
                    copy(tile, tileX * MapTile.WIDE - west, tileZ * MapTile.WIDE - north, scale.dots, out);
                }
            }
        }
        addPin(out, colour(colours.pin(), PIN_COLOUR));
        return out;
    }

    /** @param left where the tile begins in the picture, in colours; what lies outside is left out */
    private static void copy(char @NotNull [] tile, int left, int top, int dots, char @NotNull [] out) {
        int firstColumn = Math.max(0, left * dots);
        int lastColumn = Math.min(WIDTH, (left + MapTile.WIDE) * dots);
        int lastRow = Math.min(HEIGHT, (top + MapTile.WIDE) * dots);
        for (int row = Math.max(0, top * dots); row < lastRow; row += dots) {
            int from = (row / dots - top) * MapTile.WIDE - left;
            for (int column = firstColumn; column < lastColumn; column++) {
                int colour = tile[from + column / dots];
                if (colour != 0) {
                    out[row * WIDTH + column] = (char) (colour - 1);
                }
            }
            // The rows below look the same
            for (int same = row + 1; same < Math.min(HEIGHT, row + dots); same++) {
                System.arraycopy(out, row * WIDTH + firstColumn, out, same * WIDTH + firstColumn, lastColumn - firstColumn);
            }
        }
    }

    /** By hand: Java's own drawing needs parts of the system that small servers often lack. */
    private static void addPin(char @NotNull [] out, int colour) {
        float middleX = WIDTH / 2f;
        float middleY = HEIGHT / 2f - PIN_HIGH;
        int reach = (int) (PIN_ROUND + PIN_EDGE) + 2;
        for (int y = (int) middleY - reach; y < HEIGHT / 2 + 2 * PIN_EDGE; y++) {
            for (int x = (int) middleX - reach; x < middleX + reach; x++) {
                float right = Math.abs(x + .5f - middleX);
                float down = y + .5f - middleY;
                float outside = outsideOfPin(right, down);
                int at = y * WIDTH + x;
                int dot = mix(out[at], WHITE, PIN_EDGE - outside);
                dot = mix(dot, colour, -outside);
                out[at] = (char) mix(dot, WHITE, PIN_HOLE - (float) Math.hypot(right, down));
            }
        }
    }

    /** How many dots a place is outside of a drop: a circle, and below it the two lines from its sides to the tip. */
    private static float outsideOfPin(float right, float down) {
        float sine = PIN_ROUND / PIN_HIGH;
        float cosine = (float) Math.sqrt(1 - sine * sine);
        float along = down * cosine - right * sine;
        if (along <= 0) {
            return (float) Math.hypot(right, down) - PIN_ROUND;
        }
        return along > PIN_HIGH * cosine ? (float) Math.hypot(right, down - PIN_HIGH) : right * cosine + down * sine - PIN_ROUND;
    }

    /** @param share how much of the second there is, from 0 to 1 */
    private static int mix(int one, int other, float share) {
        float much = Math.clamp(share + .5f, 0, 1);
        int mixed = 0;
        for (int shift = 0; shift <= 10; shift += 5) {
            int from = one >> shift & 31;
            mixed |= Math.round(from + ((other >> shift & 31) - from) * much) << shift;
        }
        return mixed;
    }

    private static int colour(int red, int green, int blue) {
        return red >> 3 << 10 | green >> 3 << 5 | blue >> 3;
    }

    /** @param usual what counts without a colour of the owner */
    private static int colour(@Nullable String own, int usual) {
        if (own == null) {
            return usual;
        }
        int colour = Integer.parseInt(own.substring(1), 16);
        return colour(colour >> 16, colour >> 8 & 255, colour & 255);
    }

    /** @return the same with eight bits each */
    static int full(int colour) {
        return (colour >> 10) * 255 / 31 << 16 | (colour >> 5 & 31) * 255 / 31 << 8 | (colour & 31) * 255 / 31;
    }
}
