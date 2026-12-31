package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/**
 * Something that stands in the world without being a block, such as a chair.
 *
 * @param model the number of its model, or what {@link #head}, {@link #banner}, {@link #text} or {@link #map} says
 * @param x     where its middle is, in blocks, as the next two
 * @param turn  where its own directions go, and how far: three numbers for its east, three for up and three for south
 */
public record Prop(int model, double x, double y, double z, float @NotNull [] turn) {

    public static final int TURN = 9;
    private static final int BANNER = 1 << 30;
    private static final int TEXT = 1 << 29;
    private static final int MAP = 3 << 29;
    /** The name of a picture has 64 bits: 29 stand in the model, and the others in two numbers, which hold 24 of them exactly. */
    private static final int MIDDLE = 18;
    private static final int LAST = 17;

    /**
     * What stands for the head of a player instead of a model.
     *
     * @param number of its skin
     */
    public static int head(int number) {
        return number | Integer.MIN_VALUE;
    }

    /**
     * What stands for the cloth of a banner instead of a model.
     *
     * @param number of its design, below 268,435,456
     */
    public static int banner(int number) {
        return number | BANNER;
    }

    /**
     * What a map in a frame shows. Instead of a turn it has where its east and its up go, whether nothing dims it, and the rest of the
     * name of its picture.
     *
     * @param picture as {@link com.minecraftcitiesnetwork.prettymap.store.MapBook} names it
     * @param turn    as in {@link Prop}, along the axes of the world
     */
    public static @NotNull Prop map(long picture, double x, double y, double z, float @NotNull [] turn, boolean glows) {
        int middle = (int) (picture >>> LAST) & (1 << MIDDLE) - 1;
        int last = (int) picture & (1 << LAST) - 1;
        return new Prop(MAP | (int) (picture >>> MIDDLE + LAST), x, y, z, new float[] {axis(turn, 0), axis(turn, 3), glows ? 1 : 0, middle, last, 0, 0, 0, 0});
    }

    /** 0 to 5 for east, west, up, down, south and north. */
    private static int axis(float @NotNull [] turn, int from) {
        for (int i = 0; i < 3; i++) {
            if (Math.abs(turn[from + i]) > .5) {
                return i * 2 + (turn[from + i] < 0 ? 1 : 0);
            }
        }
        return 0;
    }

    /**
     * What stands for a text in the air instead of a model.
     *
     * @param number below 536,870,912
     */
    public static int text(int number) {
        return number | TEXT;
    }

    /** The number of a text, or -1 for something else. @param model as a file has it */
    public static int textOf(int model) {
        return model >= TEXT && model < BANNER ? model - TEXT : -1;
    }

    /** Whether it is drawn over a block that stands at the same place. There are never so many models. */
    boolean isPartOfBlock() {
        return this.model < 0 || this.model >= BANNER && this.model < MAP;
    }
}
