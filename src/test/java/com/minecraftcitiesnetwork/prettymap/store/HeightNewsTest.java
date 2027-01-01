package com.minecraftcitiesnetwork.prettymap.store;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class HeightNewsTest {

    private static HeightNews news(int from, int count, int perPlace) {
        HeightNews news = new HeightNews();
        for (int i = from; i < from + count; i++) {
            news.add(i, i % 256, new GroundMap.Place(i / perPlace, 0));
        }
        return news;
    }

    @Test
    void fewHeightsAreToldOneByOne() {
        HeightNews news = new HeightNews();
        Assertions.assertTrue(news.isEmpty());
        Assertions.assertTrue(news.areFew());
        news.addAll(news(0, 600, 100));
        news.addAll(news(600, 400, 100));
        Assertions.assertFalse(news.isEmpty());
        Assertions.assertTrue(news.areFew());
        Assertions.assertEquals(1000, news.heights().size());
        Assertions.assertArrayEquals(new long[] {999, 999 % 256}, news.heights().getLast());
        Assertions.assertEquals(10, news.places().size());
    }

    @Test
    void ofManyOnlyThePlacesAreTold() {
        for (HeightNews news : List.of(news(0, 1001, 1000), news(0, 100_000, 6250))) {
            Assertions.assertFalse(news.areFew());
            Assertions.assertTrue(news.heights().isEmpty());
            Assertions.assertFalse(news.places().isEmpty());
        }
        HeightNews news = news(0, 999, 1000);
        news.addAll(news(999, 2, 1000));
        Assertions.assertFalse(news.areFew());
        Assertions.assertEquals(List.of(new GroundMap.Place(0, 0), new GroundMap.Place(1, 0)), news.places());
        // What comes after that is no less
        news.addAll(news(5000, 1, 1000));
        Assertions.assertFalse(news.areFew());
        Assertions.assertEquals(3, news.places().size());
    }

    @Test
    void ofManyPlacesNothingIsToldButThatThereIsSomething() {
        HeightNews news = news(0, 1700, 100);
        Assertions.assertFalse(news.areFew());
        Assertions.assertTrue(news.places().isEmpty());
        Assertions.assertFalse(news.isEmpty());
        HeightNews together = news(0, 900, 100);
        together.addAll(news(900, 800, 100));
        Assertions.assertTrue(together.places().isEmpty());
        // A few heights far apart are told all the same
        Assertions.assertEquals(50, news(0, 50, 1).heights().size());
    }
}
