package com.minecraftcitiesnetwork.prettymap.city;

/** What a biome paints grass, leaves and water with: red, green and blue in one number each. */
public record BiomeColours(int grass, int leaves, int water) {

    /** Which of the three a block is painted with. The page knows these numbers too. */
    public static final int GRASS = 1;
    public static final int LEAVES = 2;
    public static final int WATER = 3;

    public int of(int paint) {
        return paint == GRASS ? this.grass : paint == LEAVES ? this.leaves : this.water;
    }
}
