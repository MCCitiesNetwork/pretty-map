package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The signs of a piece that somebody can see and that have something on them. They stand behind its props, in a few bytes each, as
 * towns are full of them. What is on them is not in there: pages ask for that once somebody is near.
 *
 * @param outside how many of them, from the first on, are not in rooms
 * @param texts   another number, below 2^52, when any of them says something else
 */
public record SeenSigns(@NotNull List<Sign> all, int outside, long texts) {

    /** Hanging signs have this number and those above it. */
    public static final int HANGING = 20;
    /** These are added to the light of a sign. */
    public static final int FRONT_GLOWS = 8;
    public static final int BACK_GLOWS = 16;
    private static final int HEAD = 16;
    private static final int COLUMNS = 6;
    private static final int TEXT_BITS = 52;
    private static final long FNV_START = 0xcbf29ce484222325L;
    private static final long FNV_STEP = 0x100000001b3L;

    /**
     * One sign.
     *
     * @param x     where its block is from the corner of the piece, in blocks, as z
     * @param y     the same from the lowest block of the map
     * @param stand how it stands: 0 to 15 on a post, turned by so many sixteenths, 16 to 19 on a wall, looking south, west, north or
     *              east, and from {@link #HANGING} on the same for hanging ones
     * @param light how light it is there, from 0 to 6, plus 8 when its front glows, and 16 when its back does
     */
    public record Sign(int x, int y, int z, int stand, int light) {

        public boolean isHanging() {
            return this.stand >= HANGING;
        }
    }

    /** Sums up what stands on signs, in their order. */
    public static long sum(@NotNull List<String> texts) {
        long sum = FNV_START;
        for (String text : texts) {
            for (int i = 0; i < text.length(); i++) {
                sum = (sum ^ text.charAt(i)) * FNV_STEP;
            }
            sum = (sum ^ Character.MAX_VALUE) * FNV_STEP;
        }
        return (sum ^ sum >>> TEXT_BITS) & (1L << TEXT_BITS) - 1;
    }

    int bytes() {
        // The next piece in the file begins at a multiple of four
        return HEAD + (this.all.size() * COLUMNS + 3 & ~3);
    }

    void write(@NotNull ByteBuffer out) {
        out.putInt(this.outside).putInt(this.all.size() - this.outside).putLong(this.texts);
        // What is alike stands together, as that packs better
        for (int column = 0; column < COLUMNS; column++) {
            for (Sign sign : this.all) {
                out.put((byte) switch (column) {
                    case 0 -> sign.x;
                    case 1 -> sign.z;
                    case 2 -> sign.y;
                    case 3 -> sign.y >> Byte.SIZE;
                    case 4 -> sign.stand;
                    default -> sign.light;
                });
            }
        }
        for (int i = this.all.size() * COLUMNS; i % 4 != 0; i++) {
            out.put((byte) 0);
        }
    }

    /** Null when there are none. @param piece one of level 7 */
    public static @Nullable SeenSigns read(@NotNull ByteBuffer piece) {
        ByteBuffer in = piece.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int from = in.position() + PropWriter.bytesOfProps(in);
        if (from >= in.limit()) {
            return null;
        }
        int outside = in.getInt(from);
        int count = outside + in.getInt(from + 4);
        int first = from + HEAD;
        List<Sign> all = new ArrayList<>();
        for (int i = first; i < first + count; i++) {
            all.add(new Sign(in.get(i), in.get(i + 2 * count) & 255 | (in.get(i + 3 * count) & 255) << Byte.SIZE, in.get(i + count),
                    in.get(i + 4 * count), in.get(i + 5 * count)));
        }
        return new SeenSigns(List.copyOf(all), outside, in.getLong(from + 8));
    }
}
