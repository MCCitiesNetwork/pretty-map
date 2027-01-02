package com.minecraftcitiesnetwork.prettymap.build;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PaceTest {

    private final Pace pace = new Pace();

    @Test
    void nothingRestsBeforeTheFirstWork() {
        Assertions.assertTrue(this.pace.left(-7_000, 1) <= 0);
    }

    @Test
    void theRestIsCountedFromTheStartOfTheWork() {
        this.pace.add(1000, 50, 10);
        Assertions.assertEquals(450, this.pace.left(1050, 10));
        Assertions.assertEquals(0, this.pace.left(1500, 10));
    }

    @Test
    void workOfSeveralThreadsMayUseMoreThanOneCore() {
        this.pace.add(1000, 200, 200);
        Assertions.assertEquals(0, this.pace.left(1100, 200));
        Assertions.assertEquals(300, this.pace.left(1100, 50));
    }

    @Test
    void workDuringTheRestMakesItLonger() {
        this.pace.add(1000, 50, 10);
        this.pace.add(1200, 20, 10);
        Assertions.assertEquals(0, this.pace.left(1700, 10));
        // The rest is over, and what was not used of the time since then is not saved up
        this.pace.add(5000, 50, 10);
        Assertions.assertEquals(500, this.pace.left(5000, 10));
    }

    @Test
    void anotherShareCountsAtOnce() {
        this.pace.add(1000, 50, 5);
        Assertions.assertEquals(900, this.pace.left(1100, 5));
        Assertions.assertEquals(0, this.pace.left(1100, 50));
    }
}
