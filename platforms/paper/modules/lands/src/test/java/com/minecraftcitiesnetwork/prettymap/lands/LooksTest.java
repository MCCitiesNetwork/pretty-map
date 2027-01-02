package com.minecraftcitiesnetwork.prettymap.lands;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LooksTest {

    private static final int SECONDS = 10;

    /** In which of the next ticks it is time to look. */
    private static List<Integer> dueIn(Looks looks, int ticks) {
        return IntStream.range(0, ticks).filter(tick -> looks.isDue(true, SECONDS, 0, 0)).boxed().toList();
    }

    @Test
    void theFirstLookIsAtOnceAndWithoutNewsTheOthersComeSeldom() {
        Assertions.assertEquals(List.of(0, 200, 400), dueIn(new Looks(), 500));
    }

    @Test
    void aChangeIsLookedAtTwiceAsLandsTellsOfMostBeforeItMakesThem() {
        Looks looks = new Looks();
        dueIn(looks, 50);
        looks.change();
        Assertions.assertEquals(List.of(0, 20), dueIn(looks, 150));
    }

    @Test
    void manyChangesAreLookedAtOnceASecond() {
        Looks looks = new Looks();
        long times = IntStream.range(0, 200).filter(tick -> {
            looks.change();
            return looks.isDue(true, SECONDS, 0, 0);
        }).count();
        Assertions.assertEquals(10, times);
    }
}
