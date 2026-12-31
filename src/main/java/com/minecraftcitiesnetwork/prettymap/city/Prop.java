package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/**
 * Something that stands in the world without being a block, such as a chair.
 *
 * @param model the number of its model, or what {@link #head}, {@link #banner} or {@link #text} says
 * @param x     where its middle is, in blocks, as the next two
 * @param turn  where its own directions go, and how far: three numbers for its east, three for up and three for south
 */
public record Prop(int model, double x, double y, double z, float @NotNull [] turn) {

    public static final int TURN = 9;
    private static final int BANNER = 1 << 30;
    private static final int TEXT = 1 << 29;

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
        return this.model < 0 || this.model >= BANNER;
    }
}
