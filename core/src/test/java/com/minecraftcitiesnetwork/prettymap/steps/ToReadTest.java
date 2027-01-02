package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ToReadTest {

    private static final int SECONDS_BETWEEN = 1000;

    private ToRead<String> toRead = new ToRead<>(2, 20);
    private int second;

    @BeforeEach
    void readAllOnce() {
        Assertions.assertEquals(List.of("0 all"), looksIn(5, true));
    }

    /** In which second what was read. */
    private List<String> looksIn(int seconds, boolean works) {
        List<String> looks = new ArrayList<>();
        for (int i = 0; i < seconds; i++) {
            ToRead.Look<String> look = this.toRead.next(true, SECONDS_BETWEEN);
            if (look != null) {
                looks.add(this.second + " " + (look.asked() == null ? "all" : String.join(",", look.asked())));
                if (works) {
                    this.toRead.succeeded(look);
                } else {
                    this.toRead.failed();
                }
            }
            this.second++;
        }
        return looks;
    }

    @Test
    void whatIsNamedIsReadTwiceAndNothingElse() {
        this.toRead.change("a");
        Assertions.assertEquals(List.of("5 a"), looksIn(1, true));
        this.toRead.change("b");
        Assertions.assertEquals(Set.of("a", "b"), Objects.requireNonNull(this.toRead.next(true, SECONDS_BETWEEN)).asked());
        Assertions.assertEquals(List.of("6 b"), looksIn(5, true));
    }

    @Test
    void whatNobodyNamesIsSoughtTwiceAmongEverything() {
        this.toRead.changeAnything();
        Assertions.assertEquals(List.of("5 all", "6 all"), looksIn(5, true));
        this.toRead.readAll();
        Assertions.assertEquals(List.of("10 all"), looksIn(5, true));
        Assertions.assertEquals(List.of("1010 all"), looksIn(SECONDS_BETWEEN, true));
    }

    /** What was asked for is unknown until a look at everything has worked. */
    @Test
    void afterALookThatFailedEverythingIsReadAgain() {
        this.toRead.readAll();
        Assertions.assertEquals(List.of("5 all"), looksIn(1, false));
        Assertions.assertEquals(List.of("6 all"), looksIn(10, true));
        this.toRead.readAll();
        looksIn(1, true);
        this.toRead.change("a");
        looksIn(2, false);
        Assertions.assertEquals(List.of("20 all"), looksIn(10, true), "also when something was named only");
    }

    @Test
    void whatGoesOnFailingIsReadLessAndLessOften() {
        this.toRead.readAll();
        Assertions.assertEquals(List.of("5 all", "6 all", "8 all", "12 all", "20 all", "36 all", "68 all", "128 all", "188 all"), looksIn(230, false));
        this.toRead.change("a");
        Assertions.assertEquals(List.of("235 a", "236 a", "248 all"), looksIn(50, true), "What is named does not wait for that");
        this.toRead.readAll();
        looksIn(1, false);
        Assertions.assertEquals(List.of("286 all"), looksIn(10, true), "After one that worked it begins anew");
    }

    /** Each of them is followed by a look at everything, and another failure must not put that off without an end. */
    @Test
    void whatGoesOnFailingAndChangingIsReadAsAWholeAllTheSame() {
        List<String> looks = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            this.toRead.change("a");
            looks.addAll(looksIn(1, false));
        }
        Assertions.assertEquals(List.of("6 all", "8 all", "12 all", "20 all", "36 all"), looks.stream().filter(look -> look.endsWith("all")).toList());
    }

    /** Another thread shows what was read, so it may say so late. */
    @Test
    void aLookThatWorkedSaysNothingOfOneThatBeganAfterIt() {
        this.toRead.changeAnything();
        ToRead.Look<String> first = Objects.requireNonNull(this.toRead.next(true, SECONDS_BETWEEN));
        Assertions.assertNotNull(this.toRead.next(true, SECONDS_BETWEEN));
        this.toRead.failed();
        this.toRead.succeeded(first);
        Assertions.assertNotNull(this.toRead.next(true, SECONDS_BETWEEN));
    }

    @Test
    void whoeverAsksInEachTickLooksAtOnceButNotTwiceInASecond() {
        this.toRead = new ToRead<>(2, 1);
        List<Integer> ticks = new ArrayList<>();
        for (int tick = 0; tick < 100; tick++) {
            if (tick == 50 || tick == 55) {
                this.toRead.changeAnything();
            }
            if (this.toRead.next(tick != 75, SECONDS_BETWEEN) != null) {
                ticks.add(tick);
            }
        }
        Assertions.assertEquals(List.of(0, 50, 70, 90), ticks);
    }

    /** Or a plugin that has very much and changes all the time would keep the server busy without an end. */
    @Test
    void afterALongLookItRestsForAsLong() {
        this.toRead = new ToRead<>(1, 1);
        List<Integer> ticks = new ArrayList<>();
        int busyUntil = 0;
        for (int tick = 0; tick < 200; tick++) {
            this.toRead.changeAnything();
            if (this.toRead.next(tick >= busyUntil, SECONDS_BETWEEN) != null) {
                ticks.add(tick);
                busyUntil = tick + (tick < 100 ? 31 : 6);
            }
        }
        Assertions.assertEquals(List.of(0, 60, 120, 140, 160, 180), ticks);
    }
}
