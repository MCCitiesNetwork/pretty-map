package com.minecraftcitiesnetwork.prettymap.build;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ForecastTest {

    private final Forecast forecast = new Forecast();

    /** Draws so many in each second, and returns what it says in the end. */
    private long draw(long from, int seconds, int left, int each) {
        long says = Forecast.UNKNOWN;
        for (int i = 0; i <= seconds; i++) {
            says = this.forecast.after(from + i * 1000L, left - i * each);
        }
        return says;
    }

    @Test
    void theRestGoesAsQuicklyAsBefore() {
        Assertions.assertEquals(Forecast.UNKNOWN, draw(0, 10, 1000, 10), "too soon");
        Assertions.assertEquals(40_000, draw(11_000, 49, 890, 10));
        Assertions.assertEquals(0, this.forecast.after(100_000, 0));
    }

    @Test
    void onlyTheLastMinutesCount() {
        draw(0, 1000, 100_000, 50);
        Assertions.assertEquals(49_000_000, draw(1_001_000, 400, 49_400, 1), 200_000);
    }

    @Test
    void nobodyKnowsWhileNothingMovesOrAfterItBeganAnew() {
        Assertions.assertEquals(Forecast.UNKNOWN, draw(0, 60, 500, 0));
        Assertions.assertNotEquals(Forecast.UNKNOWN, draw(61_000, 60, 400, 1));
        Assertions.assertEquals(Forecast.UNKNOWN, this.forecast.after(125_000, 5000), "a redraw");
        draw(126_000, 60, 5000, 1);
        this.forecast.forget();
        Assertions.assertEquals(Forecast.UNKNOWN, this.forecast.after(190_000, 4900));
    }
}
