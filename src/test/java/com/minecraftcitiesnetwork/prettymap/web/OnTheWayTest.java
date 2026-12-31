package com.minecraftcitiesnetwork.prettymap.web;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OnTheWayTest {

    private static final int ONE = 1;
    private static final int OTHER = 2;
    private static final int SIZE = 100_000;

    private final OnTheWay onTheWay = new OnTheWay(10 * SIZE);

    @Test
    void whatManyGetCountsOnce() {
        byte[] markers = new byte[4 * SIZE];
        for (int i = 0; i < 10; i++) {
            this.onTheWay.add(i, markers);
            this.onTheWay.add(i, markers);
        }
        Assertions.assertEquals(4 * SIZE + 20 * OnTheWay.EACH, this.onTheWay.size());
        Assertions.assertFalse(this.onTheWay.isTooMuchFor(ONE));
        // Looks the same, but needs memory of its own
        this.onTheWay.add(ONE, new byte[4 * SIZE]);
        Assertions.assertEquals(8 * SIZE + 21 * OnTheWay.EACH, this.onTheWay.size());
    }

    @Test
    void nobodyGetsMoreThanIsLeftForOthers() {
        this.onTheWay.add(ONE, new byte[4 * SIZE]);
        Assertions.assertFalse(this.onTheWay.isTooMuchFor(ONE));
        this.onTheWay.add(ONE, new byte[SIZE]);
        Assertions.assertTrue(this.onTheWay.isTooMuchFor(ONE));
        Assertions.assertFalse(this.onTheWay.isTooMuchFor(OTHER));
        this.onTheWay.add(OTHER, new byte[5 * SIZE]);
        Assertions.assertTrue(this.onTheWay.isTooMuchFor(OTHER));
        Assertions.assertTrue(this.onTheWay.isTooMuchFor(3), "nothing is left");
    }

    @Test
    void manyEmptyAnswersAreTooMuchAsWell() {
        byte[] nothing = {};
        for (int i = 0; i < 10 * SIZE / OnTheWay.EACH; i++) {
            this.onTheWay.add(ONE, nothing);
        }
        Assertions.assertTrue(this.onTheWay.isTooMuchFor(ONE));
    }

    @Test
    void countsUntilTheLastOneHasIt() {
        byte[] piece = new byte[10 * SIZE];
        this.onTheWay.add(ONE, piece);
        this.onTheWay.add(OTHER, piece);
        this.onTheWay.add(ONE, piece);
        this.onTheWay.remove(ONE, piece);
        this.onTheWay.remove(OTHER, piece);
        Assertions.assertTrue(this.onTheWay.isTooMuchFor(ONE));
        this.onTheWay.remove(ONE, piece);
        Assertions.assertFalse(this.onTheWay.isTooMuchFor(ONE));
        Assertions.assertEquals(0, this.onTheWay.size());
    }
}
