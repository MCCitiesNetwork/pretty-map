package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Finds the ground around houses and trees: near the lowest of all heights around each spot. */
final class LowGround {

    private LowGround() {
    }

    /**
     * @param heights row by row, with so many more around the place on each side as count for a spot
     * @param wide    how many are in a row of them
     * @param near    how far from a spot a height may be to count for it, in both directions
     * @param low     how many of these heights may be lower than the ground at most
     * @return the ground of the place, row by row, without what lies around it
     */
    static byte @NotNull [] of(byte @NotNull [] heights, int wide, int near, int low) {
        int across = wide - 2 * near;
        int deep = heights.length / wide - 2 * near;
        byte[] ground = new byte[across * deep];
        if (Arrays.mismatch(heights, 0, heights.length - 1, heights, 1, heights.length) < 0) {
            Arrays.fill(ground, heights[0]);
            return ground;
        }
        int[] counts = new int[256];
        for (int z = 0; z < deep; z++) {
            Arrays.fill(counts, 0);
            int found = 0;
            // How many are lower than that
            int lower = 0;
            for (int x = 0; x < across; x++) {
                for (int row = z; row <= z + 2 * near; row++) {
                    for (int column = x == 0 ? 0 : x + 2 * near; column <= x + 2 * near; column++) {
                        int height = heights[row * wide + column] & 255;
                        counts[height]++;
                        lower += height < found ? 1 : 0;
                    }
                    if (x > 0) {
                        int height = heights[row * wide + x - 1] & 255;
                        counts[height]--;
                        lower -= height < found ? 1 : 0;
                    }
                }
                // It moves by little from spot to spot
                while (lower > low) {
                    lower -= counts[--found];
                }
                while (lower + counts[found] <= low) {
                    lower += counts[found++];
                }
                ground[z * across + x] = (byte) found;
            }
        }
        return ground;
    }
}
