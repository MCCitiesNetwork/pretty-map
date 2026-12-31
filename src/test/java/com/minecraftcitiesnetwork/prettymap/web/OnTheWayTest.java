package com.minecraftcitiesnetwork.prettymap.web;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OnTheWayTest {

    private final OnTheWay onTheWay = new OnTheWay(10);

    @Test
    void whatManyGetCountsOnce() {
        byte[] markers = new byte[9];
        for (int i = 0; i < 100; i++) {
            this.onTheWay.add(markers);
        }
        Assertions.assertFalse(this.onTheWay.isFull());
        // Looks the same, but needs memory of its own
        this.onTheWay.add(new byte[9]);
        Assertions.assertTrue(this.onTheWay.isFull());
    }

    @Test
    void countsUntilTheLastOneHasIt() {
        byte[] piece = new byte[10];
        this.onTheWay.add(piece);
        this.onTheWay.add(piece);
        this.onTheWay.remove(piece);
        Assertions.assertTrue(this.onTheWay.isFull());
        this.onTheWay.remove(piece);
        Assertions.assertFalse(this.onTheWay.isFull());
        Assertions.assertEquals(0, this.onTheWay.size());
    }
}
