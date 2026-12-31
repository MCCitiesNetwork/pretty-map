package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What the map has to know about each kind of block. Kinds are numbered in the order they were first met. */
public interface Looks {

    int AIR = 0;
    /** Never seen from outside: caves, cellars, and the inside of hills and walls. */
    int HIDDEN = 65535;
    /** The air of rooms behind glass, which the page draws only from close by. */
    int ROOM = 65534;

    BiomeColours WHITE = new BiomeColours(0xffffff, 0xffffff, 0xffffff);
    /** Where nobody knows of a biome. */
    String USUAL_BIOME = "minecraft:plains";

    int numberOf(@NotNull String state);

    /** Fills its whole place and lets no light through. */
    boolean isSolid(int state);

    boolean isGlass(int state);

    boolean isWater(int state);

    /**
     * Red, green and blue from 0 to 255, without what a biome paints. Above them lies which of the {@link BiomeColours} a
     * block is painted with, or 0, as hardly any is and asking for that too would take time.
     */
    int colour(int state);

    /** The colour of what is painted, before it is. Comes on top of {@link #colour}. */
    default int painted(int state) {
        return 0;
    }

    /** How a block looks from the side, as {@link #colour} says it of its top. */
    default int side(int state) {
        return colour(state);
    }

    /** What is painted of its sides, as {@link #painted} says it of its top. */
    default int paintedSide(int state) {
        return painted(state);
    }

    /**
     * The colours of a biome. Equal ones are the same object.
     *
     * @param x and z are where it is, as swamps have grass of two colours
     */
    default @NotNull BiomeColours biome(@NotNull String name, int x, int z) {
        return WHITE;
    }

    /**
     * How the part of a block stands that has a look of its own, such as the cloth of a banner.
     *
     * @param kind   of what it is part
     * @param colour of a banner, as the game calls it. Empty for others
     * @param x      where its middle is, seen from the corner of the block, as the next two
     * @param turn   as {@link Prop#turn}
     */
    record Stand(@NotNull BlockDetail.Kind kind, @NotNull String colour, float x, float y, float z, float @NotNull [] turn) {
    }

    /** Null for blocks that all look the same. */
    default @Nullable Stand stand(int state) {
        return null;
    }

    /** How a sign stands, as {@link SeenSigns.Sign} has it, or -1 for other blocks. */
    default int sign(int state) {
        return -1;
    }

    /** How much of its place a block fills, from 0 to 1. */
    float fill(int state);

    /** How much of what lies behind it a block hides that is half clear, such as ice, from 0 to 1. Water has its own rule. */
    default float dense(int state) {
        return 1;
    }

    /** How much of the block below it a block without a place of its own hides, such as grass or snow, from 0 to 1. */
    default float cover(int state) {
        return .65f;
    }
}
