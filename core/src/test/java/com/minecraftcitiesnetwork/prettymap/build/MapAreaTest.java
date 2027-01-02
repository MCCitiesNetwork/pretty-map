package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MapAreaTest {

    @Test
    void aPatchThatOnlyTouchesTheCircleIsLeftOut() {
        MapArea area = new MapArea(3000, 3000, 3000, 126);
        Assertions.assertTrue(area.holds(11, 0));
        Assertions.assertFalse(area.holds(11, -1), "it ends where the circle begins");
    }

    @Test
    void everyPatchLiesOnTheGround() {
        for (int middle = -9000; middle <= 9000; middle += 500) {
            MapArea area = new MapArea(middle, -middle, 1000, 126);
            int size = area.size() * Patch.Ground.SPOT;
            for (int z = -50; z < 50; z++) {
                for (int x = -50; x < 50; x++) {
                    boolean isInside = x * Patch.SIZE >= area.west() && (x + 1) * Patch.SIZE <= area.west() + size
                            && z * Patch.SIZE >= area.north() && (z + 1) * Patch.SIZE <= area.north() + size;
                    Assertions.assertTrue(isInside || !area.holds(x, z));
                }
            }
        }
    }

    @Test
    void aMapWithCornersReachesIntoThem() {
        MapArea area = new MapArea(0, 0, 2048, 1024, 63);
        Assertions.assertTrue(area.holds(2047 / Patch.SIZE, 1023 / Patch.SIZE), "the corner");
        Assertions.assertFalse(area.holds(0, 1024 / Patch.SIZE), "beyond its south");
        Assertions.assertFalse(area.holds(2048 / Patch.SIZE, 0), "beyond its east");
        Assertions.assertTrue(area.holdsBlock(-2048, 1023), "a block in the corner");
        Assertions.assertFalse(area.holdsBlock(0, 1024 + Patch.SIZE));
        Assertions.assertTrue(area.mayShow(2040 / 16, 1016 / 16));
        Assertions.assertTrue(area.north() <= -1024 && area.north() > -1024 - GroundMap.STEP);
        Assertions.assertTrue(area.size() * Patch.Ground.SPOT >= 4096);
    }
}
