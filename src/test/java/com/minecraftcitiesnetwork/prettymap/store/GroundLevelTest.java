package com.minecraftcitiesnetwork.prettymap.store;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class GroundLevelTest {

    private static final int SIZE = 128;

    private final GroundLevel level = new GroundLevel(SIZE);
    /** What should float where, by row and column. */
    private final Map<Integer, Long> wanted = new HashMap<>();

    private void set(int spot, long floating) {
        Long before = floating == 0 ? this.wanted.remove(spot) : this.wanted.put(spot, floating);
        boolean isOther = floating != (before == null ? 0 : before);
        Assertions.assertEquals(isOther, this.level.setFloating(spot % SIZE, spot / SIZE, floating));
    }

    private void compareAll() {
        for (int spot = 0; spot < SIZE * SIZE; spot++) {
            Assertions.assertEquals(this.wanted.getOrDefault(spot, 0L), this.level.floating(spot % SIZE, spot / SIZE));
        }
    }

    @Test
    void whatFloatsComesAndGoesInAnyOrder() {
        Random random = new Random(7);
        compareAll();
        // More and more, then all of it full, then less and less
        for (int chance : new int[] {90, 90, 100, 50, 10}) {
            for (int i = 0; i < SIZE * SIZE; i++) {
                set(random.nextInt(SIZE * SIZE), random.nextInt(100) < chance ? 1 + random.nextLong(1L << 48) : 0);
            }
            compareAll();
        }
        for (int spot = 0; spot < SIZE * SIZE; spot++) {
            set(spot, spot + 1);
        }
        compareAll();
        for (int spot = 0; spot < SIZE * SIZE; spot++) {
            set(spot, 0);
        }
        compareAll();
    }
}
