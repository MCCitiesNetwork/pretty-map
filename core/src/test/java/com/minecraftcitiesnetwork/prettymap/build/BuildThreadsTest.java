package com.minecraftcitiesnetwork.prettymap.build;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BuildThreadsTest {

    private static final long GIGABYTE = 1L << 30;

    @Test
    void oneCoreDrawsAlone() {
        Assertions.assertEquals(1, BuildThreads.count(1, 16, 16 * GIGABYTE));
        Assertions.assertEquals(1, BuildThreads.count(100, 16, 16 * GIGABYTE));
    }

    @Test
    void moreCoresGetMoreBuilders() {
        Assertions.assertEquals(2, BuildThreads.count(200, 16, 16 * GIGABYTE));
        Assertions.assertEquals(3, BuildThreads.count(400, 16, 16 * GIGABYTE));
        Assertions.assertEquals(7, BuildThreads.count(1000, 10, 10 * GIGABYTE));
        Assertions.assertEquals(21, BuildThreads.count(3200, 32, 16 * GIGABYTE));
    }

    @Test
    void thereAreNoMoreThanTheComputerHasRoomFor() {
        Assertions.assertEquals(2, BuildThreads.count(800, 16, GIGABYTE));
        Assertions.assertEquals(1, BuildThreads.count(800, 16, GIGABYTE / 4));
        Assertions.assertEquals(3, BuildThreads.count(800, 4, 16 * GIGABYTE));
        Assertions.assertEquals(1, BuildThreads.count(800, 1, 16 * GIGABYTE));
        Assertions.assertEquals(9, BuildThreads.count(Integer.MAX_VALUE, 10, 16 * GIGABYTE));
    }
}
