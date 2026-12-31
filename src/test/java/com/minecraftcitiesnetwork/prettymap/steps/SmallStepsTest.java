package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SmallStepsTest {

    private static final long STEP = SmallSteps.WORK / 10;

    private final List<Runnable> now = new ArrayList<>();
    private final List<Runnable> next = new ArrayList<>();
    private final StringBuilder done = new StringBuilder();
    private long time;
    private final SmallSteps steps = new SmallSteps((work, ticks) -> (ticks == 0 ? this.now : this.next).add(work), () -> this.time);

    /** Takes a tenth of what there is in a tick for each step. */
    private void begin(char name, int count) {
        int[] left = {count};
        this.steps.begin(() -> {
            this.time += STEP;
            this.done.append(name);
            return --left[0] > 0;
        });
    }

    /** Returns what was done in it. */
    private String tick() {
        this.done.setLength(0);
        this.now.addAll(this.next);
        this.next.clear();
        List<Runnable> all = List.copyOf(this.now);
        this.now.clear();
        all.forEach(Runnable::run);
        return this.done.toString();
    }

    @Test
    void allWorkTogetherTakesOnlySoMuchOfATick() {
        begin('a', 25);
        begin('b', 8);
        Assertions.assertEquals("a".repeat(10), tick());
        Assertions.assertEquals("bbbbbbbbaa", tick(), "Who waited goes first");
        Assertions.assertEquals("a".repeat(10), tick());
        Assertions.assertEquals("aaa", tick());
        Assertions.assertEquals("", tick());
        Assertions.assertTrue(this.now.isEmpty() && this.next.isEmpty(), "Nothing runs while there is nothing to do");
        begin('c', 1);
        Assertions.assertEquals("c", tick());
    }

    @Test
    void oneThatFailsDoesNotHoldUpTheOthers() {
        this.steps.begin(() -> {
            throw new IllegalStateException("This one fails");
        });
        begin('b', 3);
        Assertions.assertThrows(IllegalStateException.class, this::tick);
        Assertions.assertEquals("bbb", tick());
    }
}
