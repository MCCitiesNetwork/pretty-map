package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/**
 * Something that stands in the world without being a block, such as a chair.
 *
 * @param model the number of its model, or what {@link #head} or {@link #banner} says
 * @param x     where its middle is, in blocks, as the next two
 * @param turn  where its own directions go, and how far: three numbers for its east, three for up and three for south
 */
public record Prop(int model, double x, double y, double z, float @NotNull [] turn) {

    public static final int TURN = 9;
    private static final int BANNER = 1 << 30;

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

    /** Whether it is drawn over a block that stands at the same place. There are never so many models. */
    boolean isPartOfBlock() {
        return this.model < 0 || this.model >= BANNER;
    }
}
