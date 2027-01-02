package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SoughtTest {

    private final List<Integer> many = IntStream.range(0, 1_000).boxed().toList();
    private final List<Integer> found = new ArrayList<>();

    private int steps(Sought<Integer> sought) {
        int steps = 1;
        while (sought.goOn(this.found::add)) {
            steps++;
        }
        return steps;
    }

    @Test
    void findsAllInStepsOfOne() {
        Assertions.assertEquals(1_000, steps(new Sought<>(this.many, any -> true)));
        Assertions.assertEquals(this.many, this.found);
    }

    @Test
    void goesPastTheOthersInFewSteps() {
        int steps = steps(new Sought<>(this.many, Set.of(0, 500, 501, 999)::contains));
        Assertions.assertEquals(List.of(0, 500, 501, 999), this.found);
        Assertions.assertTrue(steps < 20, steps + " steps");
    }

    @Test
    void findsNothingAmongNone() {
        Assertions.assertFalse(new Sought<>(List.<Integer>of(), any -> true).goOn(this.found::add));
        Assertions.assertEquals(List.of(), this.found);
    }
}
