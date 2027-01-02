package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SmallStepsTest {

    private static final long STEP = SmallSteps.WORK / 10;

    private final Ticks ticks = new Ticks();
    private final SmallSteps steps = this.ticks.steps();
    private final StringBuilder done = new StringBuilder();

    /** Takes a tenth of what there is in a tick for each step. */
    private SmallSteps.Work work(char name, int count) {
        int[] left = {count};
        return () -> {
            this.ticks.take(STEP);
            this.done.append(name);
            return --left[0] > 0;
        };
    }

    private void begin(char name, int count) {
        this.steps.begin(work(name, count));
    }

    /** Returns what was done in it. */
    private String tick() {
        this.done.setLength(0);
        this.ticks.pass();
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
        Assertions.assertFalse(this.ticks.isPlanned(), "Nothing runs while there is nothing to do");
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

    @Test
    void whatAStepBeginsSharesTheSameTime() {
        this.steps.begin(() -> {
            this.ticks.take(STEP);
            this.done.append('a');
            begin('b', 30);
            return false;
        });
        Assertions.assertEquals("a" + "b".repeat(9), tick());
        Assertions.assertEquals("b".repeat(10), tick());
        begin('c', 1);
        Assertions.assertEquals(10, tick().length(), "So does what begins while another work waits for the next tick");
    }

    @Test
    void whatCannotWaitGoesFirstAndLeavesHalfToTheOthers() {
        begin('a', 100);
        begin('b', 100);
        tick();
        this.steps.beginFirst(work('x', 12));
        Assertions.assertEquals("xxxxxbbbbb", tick());
        Assertions.assertEquals("xxxxxaaaaa", tick());
        Assertions.assertEquals("xxbbbbbbbb", tick());
    }

    @Test
    void whatCannotWaitMayUseAllThatNobodyElseNeeds() {
        this.steps.beginFirst(work('x', 12));
        Assertions.assertEquals("x".repeat(10), tick());
        begin('a', 1);
        Assertions.assertEquals("xxa", tick());
    }

    @Test
    void severalThatCannotWaitTakeTurnsAndTheOthersAlwaysGetAStep() {
        this.steps.beginFirst(work('x', 100));
        this.steps.beginFirst(() -> {
            this.ticks.take(2 * SmallSteps.WORK);
            this.done.append('y');
            return true;
        });
        begin('a', 2);
        Assertions.assertEquals("xxxxxaa", tick());
        begin('a', 2);
        Assertions.assertEquals("ya", tick());
        Assertions.assertEquals("xxxxxa", tick());
    }

    /** Also those that had no time at all, and when a step of somebody else fails. */
    @Test
    void whatCannotWaitHearsOfEachTickInWhichItHasTo() {
        int[] waits = new int[2];
        for (int i = 0; i < 2; i++) {
            int me = i;
            SmallSteps.Work slow = work('x', 15);
            this.steps.beginFirst(new SmallSteps.Work() {
                @Override
                public boolean goOn() {
                    return slow.goOn();
                }

                @Override
                public void waitForNextTick() {
                    waits[me]++;
                }
            });
        }
        tick();
        Assertions.assertArrayEquals(new int[] {1, 1}, waits);
        tick();
        Assertions.assertArrayEquals(new int[] {2, 2}, waits);
        this.steps.begin(() -> {
            throw new IllegalStateException("This one fails");
        });
        Assertions.assertThrows(IllegalStateException.class, this::tick);
        Assertions.assertArrayEquals(new int[] {2, 3}, waits);
        tick();
        Assertions.assertArrayEquals(new int[] {2, 3}, waits);
    }

    @Test
    void stepsOfOneTickKnowThatTheyAre() {
        List<Integer> goes = new ArrayList<>();
        this.steps.begin(() -> {
            this.ticks.take(SmallSteps.WORK / 2);
            goes.add(this.steps.goes());
            return goes.size() < 4;
        });
        tick();
        tick();
        Assertions.assertEquals(goes.get(0), goes.get(1));
        Assertions.assertNotEquals(goes.get(1), goes.get(2));
        Assertions.assertEquals(goes.get(2), goes.get(3));
    }

    /** Each work holds on to its module with all that it has, so none may stay. */
    @Test
    void nothingIsLeftAfterTheEnd() {
        begin('a', 100);
        this.steps.beginFirst(work('x', 100));
        tick();
        this.steps.stop();
        begin('b', 1);
        this.steps.beginFirst(work('y', 1));
        Assertions.assertEquals("", tick());
        Assertions.assertFalse(this.ticks.isPlanned());
    }

    @Test
    void aWorkThatEndsEverythingIsNotKeptEither() {
        this.steps.begin(() -> {
            this.done.append('a');
            this.steps.stop();
            return true;
        });
        begin('b', 1);
        Assertions.assertEquals("a", tick());
        Assertions.assertEquals("", tick());
    }
}
