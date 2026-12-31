package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PackedTopsTest {

    private static final int WIDE = PackedTops.WIDE;
    private static final int SPOTS = PackedTops.SPOTS;

    private final PackedTops packer = new PackedTops();

    /** Everything that can be asked has to say the same as the heights themselves. */
    private byte[] check(byte[] heights) {
        byte[] packed = this.packer.pack(heights);
        byte[] again = new byte[7 + heights.length];
        PackedTops.unpack(packed, again, 7);
        Assertions.assertArrayEquals(heights, Arrays.copyOfRange(again, 7, again.length));
        int[] highest = new int[64];
        int[] lowest = new int[64];
        Arrays.fill(lowest, 255);
        for (int i = 0; i < SPOTS; i++) {
            int x = i % WIDE;
            int z = i / WIDE;
            int roof = heights[i] & 255;
            int ground = heights[SPOTS + i] & 255;
            Assertions.assertEquals(roof, PackedTops.roofAt(packed, x, z));
            Assertions.assertEquals(roof | ground << 8, PackedTops.bothAt(packed, x, z));
            int block = z / 8 * 8 + x / 8;
            highest[block] = Math.max(highest[block], roof);
            lowest[block] = Math.min(lowest[block], ground);
        }
        for (int block = 0; block < 64; block++) {
            Assertions.assertEquals(highest[block], PackedTops.highest(packed, block));
            Assertions.assertEquals(lowest[block], PackedTops.lowest(packed, block));
        }
        return packed;
    }

    @Test
    void allThatWasPackedComesBack() {
        Random random = new Random(11);
        for (int most = 1; most <= 256; most = most < 20 ? most + 1 : most * 2) {
            byte[] heights = new byte[2 * SPOTS];
            for (int i = 0; i < heights.length; i++) {
                heights[i] = (byte) (random.nextInt(most) + random.nextInt(257 - most));
            }
            check(heights);
            // The largest there can be, and one alone among many that are the same
            for (int i = 0; i < heights.length; i++) {
                heights[i] = (byte) (random.nextInt(9000) == 0 ? random.nextInt(256) : 127);
            }
            check(heights);
        }
        byte[] extremes = new byte[2 * SPOTS];
        for (int i = 0; i < extremes.length; i++) {
            extremes[i] = (byte) (i % 3 == 0 ? 255 : 0);
        }
        check(extremes);
    }

    @Test
    void towersThatNeedAllBitsStayAsTheyAre() {
        byte[] heights = new byte[2 * SPOTS];
        Arrays.fill(heights, (byte) 60);
        heights[1234] = (byte) (60 + 127);
        Assertions.assertTrue(check(heights).length < SPOTS);
        heights[1234] = (byte) (60 + 128);
        Assertions.assertEquals(heights.length, check(heights).length);
        Assertions.assertNotSame(heights, check(heights), "whoever packs may change its own afterwards");
    }

    @Test
    void hillsTakeLessThanHalfAndTheSeaNothing() {
        byte[] hills = new byte[2 * SPOTS];
        Random random = new Random(4);
        for (int i = 0; i < SPOTS; i++) {
            double hill = 60 + 5 * Math.sin(i % WIDE / 9.0) + 4 * Math.cos(i / WIDE / 7.0);
            hills[SPOTS + i] = (byte) hill;
            hills[i] = (byte) (hill + (random.nextInt(3) == 0 ? 3 + random.nextInt(4) : 0));
        }
        int size = check(hills).length;
        Assertions.assertTrue(size < hills.length / 2, size + " bytes");
        byte[] sea = new byte[2 * SPOTS];
        Arrays.fill(sea, (byte) 63);
        Assertions.assertSame(check(sea), check(sea), "kept once for all of the sea");
        sea[SPOTS + 5] = 62;
        check(sea);
    }
}
