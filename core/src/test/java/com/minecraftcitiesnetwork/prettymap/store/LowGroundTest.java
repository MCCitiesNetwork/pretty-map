package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LowGroundTest {

    @Test
    void theGroundIsTheNinthLowestOfAllAround() {
        Random random = new Random(3);
        for (int round = 0; round < 60; round++) {
            int across = 1 + random.nextInt(20);
            int deep = 1 + random.nextInt(20);
            int wide = across + 8;
            byte[] heights = new byte[wide * (deep + 8)];
            int most = round % 6 == 0 ? 1 : 1 + random.nextInt(256);
            for (int i = 0; i < heights.length; i++) {
                heights[i] = (byte) (255 - random.nextInt(most) * random.nextInt(2));
            }
            byte[] expected = new byte[across * deep];
            for (int i = 0; i < expected.length; i++) {
                int[] near = new int[81];
                for (int k = 0; k < near.length; k++) {
                    near[k] = heights[(i / across + k / 9) * wide + i % across + k % 9] & 255;
                }
                Arrays.sort(near);
                expected[i] = (byte) near[8];
            }
            Assertions.assertArrayEquals(expected, LowGround.of(heights, wide, 4, 8));
        }
    }
}
