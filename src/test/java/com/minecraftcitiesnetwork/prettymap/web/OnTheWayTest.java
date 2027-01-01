package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OnTheWayTest {

    private static final int SIZE = 100_000;

    private long now;
    private final OnTheWay onTheWay = new OnTheWay(100 * SIZE, () -> this.now);
    private final List<Turn> woken = new ArrayList<>();
    private final List<Turn> refused = new ArrayList<>();

    private final class Turn extends OnTheWay.Turn {

        private Turn(long visitor, boolean isForPage) {
            super(visitor, isForPage);
        }

        @Override
        void goOn() {
            OnTheWayTest.this.woken.add(this);
        }

        @Override
        void tooLate() {
            OnTheWayTest.this.refused.add(this);
        }

        private OnTheWay.@NotNull Room enter() {
            return OnTheWayTest.this.onTheWay.enter(this, true);
        }

        private boolean take(byte @NotNull [] content) {
            return OnTheWayTest.this.onTheWay.take(this, content);
        }

        private void leave() {
            OnTheWayTest.this.onTheWay.leave(this);
        }
    }

    private @NotNull Turn turn(long visitor) {
        return new Turn(visitor, false);
    }

    /** One that has its content. */
    private @NotNull Turn with(long visitor, byte @NotNull [] content) {
        Turn turn = turn(visitor);
        Assertions.assertEquals(OnTheWay.Room.NOW, turn.enter());
        Assertions.assertTrue(turn.take(content));
        return turn;
    }

    @Test
    void whatManyGetCountsOnce() {
        byte[] markers = new byte[4 * SIZE];
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            turns.add(with(i, markers));
        }
        Assertions.assertEquals(4 * SIZE + 10 * OnTheWay.EACH, this.onTheWay.size());
        turns.removeFirst().leave();
        Assertions.assertEquals(4 * SIZE + 9 * OnTheWay.EACH, this.onTheWay.size(), "others still need it");
        turns.forEach(Turn::leave);
        Assertions.assertEquals(0, this.onTheWay.size());
        // Leaving twice changes nothing
        turns.getFirst().leave();
        Assertions.assertEquals(0, this.onTheWay.size());
    }

    @Test
    void whoeverWantsMoreThanTheirShareWaits() {
        Turn first = with(1, new byte[4 * SIZE]);
        Turn second = turn(1);
        Assertions.assertEquals(OnTheWay.Room.NOW, second.enter(), "nobody knows how large it is");
        Assertions.assertFalse(second.take(new byte[3 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, second.enter());
        Turn third = turn(1);
        Assertions.assertEquals(OnTheWay.Room.LATER, third.enter(), "not before the one that waits already");
        Turn other = with(2, new byte[5 * SIZE]);
        Assertions.assertEquals(List.of(), this.woken);
        first.leave();
        Assertions.assertEquals(List.of(second, third), this.woken);
        Assertions.assertTrue(second.take(new byte[3 * SIZE]));
        Assertions.assertTrue(third.take(new byte[SIZE / 2]));
        List.of(second, third, other).forEach(Turn::leave);
        Assertions.assertEquals(0, this.onTheWay.size());
        Assertions.assertEquals(0, this.onTheWay.waiting());
    }

    @Test
    void visitorsGetTheirTurnsOneAfterTheOther() {
        Turn large = with(9, new byte[60 * SIZE]);
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Turn turn = turn(i / 3);
            Assertions.assertEquals(OnTheWay.Room.LATER, turn.enter());
            turns.add(turn);
        }
        large.leave();
        Assertions.assertEquals(List.of(turns.get(0), turns.get(3), turns.get(1), turns.get(4), turns.get(2), turns.get(5)), this.woken);
    }

    /** Whatever the sizes of their files, as small ones would fill what large ones leave. */
    @Test
    void someWhoTakeNothingLeaveRoomForOthers() {
        this.onTheWay.allow(1000 * SIZE);
        for (int visitor = 0; visitor < 30; visitor++) {
            for (int size : new int[] {20 * SIZE, 2 * SIZE, SIZE / 10, SIZE / 100}) {
                Turn turn = turn(visitor);
                while (turn.enter() == OnTheWay.Room.NOW && turn.take(new byte[size])) {
                    turn = turn(visitor);
                }
                this.onTheWay.giveUp(turn);
            }
        }
        with(100, new byte[SIZE / 10]);
        Assertions.assertTrue(new Turn(100, true).take(new byte[SIZE]));
    }

    @Test
    void manyWhoWaitAreTooMuchAsWell() {
        with(1, new byte[60 * SIZE]);
        int waiting = 0;
        while (turn(2).enter() == OnTheWay.Room.LATER) {
            waiting++;
        }
        Assertions.assertEquals(62.5 * SIZE / 3 / OnTheWay.EACH, waiting, 2);
        Assertions.assertEquals(OnTheWay.Room.NEVER, turn(2).enter());
        Assertions.assertEquals(OnTheWay.Room.LATER, turn(3).enter());
        // The page is there all the same
        Assertions.assertTrue(new Turn(2, true).take(new byte[SIZE]));
    }

    @Test
    void somethingLargerThanAllGetsItsTurn() {
        Turn small = with(1, new byte[6 * SIZE]);
        Turn large = turn(2);
        Assertions.assertFalse(large.take(new byte[200 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, large.enter());
        small.leave();
        Assertions.assertEquals(List.of(large), this.woken);
        Assertions.assertTrue(large.take(new byte[200 * SIZE]));
        large.leave();
        Assertions.assertEquals(0, this.onTheWay.size());
    }

    /** Or whoever asks for thousands of files would hold some of them for hours, each until it is cut off. */
    @Test
    void whatIsCutOffMakesRoomForOthersOnly() {
        Turn large = with(1, new byte[4 * SIZE]);
        Turn first = turn(1);
        Turn same = turn(1);
        Assertions.assertFalse(first.take(new byte[4 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, first.enter());
        Assertions.assertEquals(OnTheWay.Room.LATER, same.enter());
        with(3, new byte[30 * SIZE]);
        Turn other = turn(2);
        Assertions.assertFalse(other.take(new byte[5 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, other.enter());
        this.now += OnTheWay.PATIENCE + 1;
        large.leave();
        Assertions.assertEquals(List.of(other), this.woken);
        // At once, as nobody may ever say that their connection has ended
        Assertions.assertEquals(List.of(first, same), this.refused);
        Assertions.assertEquals(0, this.onTheWay.waiting());
        Assertions.assertFalse(this.onTheWay.giveUp(same), "somebody answers it already");
        with(1, new byte[SIZE]);
    }

    @Test
    void whoeverTakesNothingDoesNotWaitLongerThanThat() {
        Turn large = with(1, new byte[4 * SIZE]);
        Turn first = turn(1);
        Turn same = turn(1);
        Assertions.assertFalse(first.take(new byte[4 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, first.enter());
        Assertions.assertEquals(OnTheWay.Room.LATER, same.enter());
        this.now += OnTheWay.PATIENCE + 1;
        // Anything that happens shows it. The one behind would have room
        this.onTheWay.giveUp(first);
        Assertions.assertEquals(List.of(), this.woken);
        Assertions.assertEquals(List.of(same), this.refused);
        large.leave();
        Assertions.assertEquals(0, this.onTheWay.size());
    }

    @Test
    void whoeverWaitsForOthersLosesNoPatience() {
        Turn large = with(2, new byte[60 * SIZE]);
        List<Turn> turns = List.of(turn(1), turn(1));
        for (Turn turn : turns) {
            Assertions.assertEquals(OnTheWay.Room.LATER, turn.enter());
        }
        this.now += OnTheWay.PATIENCE + 1;
        this.onTheWay.goesOn(large);
        large.leave();
        Assertions.assertEquals(turns, this.woken);
        // One comes too late for a visitor who only now got something
        Turn third = turn(1);
        Assertions.assertTrue(turns.getFirst().take(new byte[4 * SIZE]));
        Assertions.assertFalse(third.take(new byte[4 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, third.enter());
        turns.getFirst().leave();
        Assertions.assertEquals(List.of(), this.refused);
        Assertions.assertEquals(3, this.woken.size());
    }

    @Test
    void nobodyLosesTheirTurnToOthers() {
        Turn large = with(1, new byte[60 * SIZE]);
        Turn turn = turn(2);
        Assertions.assertFalse(turn.take(new byte[40 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, turn.enter());
        large.leave();
        Assertions.assertEquals(List.of(turn), this.woken);
        for (int visitor = 3; visitor < 8; visitor++) {
            with(visitor, new byte[SIZE / 2]);
        }
        Assertions.assertTrue(turn.take(new byte[40 * SIZE]));
    }

    @Test
    void whoeverTakesSomethingMayWaitForLong() {
        Turn first = with(1, new byte[4 * SIZE]);
        Turn second = with(1, new byte[SIZE]);
        Turn waits = turn(1);
        Assertions.assertFalse(waits.take(new byte[5 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, waits.enter());
        this.now += OnTheWay.PATIENCE;
        this.onTheWay.goesOn(second);
        // That it was cut off says nothing
        second.leave();
        this.now += OnTheWay.PATIENCE;
        Assertions.assertFalse(this.onTheWay.isInVain(waits));
        this.onTheWay.goesOn(first);
        this.now += OnTheWay.PATIENCE;
        Assertions.assertFalse(this.onTheWay.isInVain(waits));
        this.now++;
        Assertions.assertTrue(this.onTheWay.isInVain(waits));
        Assertions.assertTrue(this.onTheWay.giveUp(waits));
        Assertions.assertFalse(this.onTheWay.giveUp(waits));
        Assertions.assertFalse(this.onTheWay.giveUp(first), "it has its turn");
        first.leave();
        Assertions.assertEquals(List.of(), this.woken);
        Assertions.assertEquals(0, this.onTheWay.size());
    }
}
