package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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
            this(visitor, visitor, isForPage);
        }

        private Turn(long address, long connection, boolean isForPage) {
            this(new OnTheWay.Who(address, connection, false), isForPage);
        }

        private Turn(OnTheWay.@NotNull Who who, boolean isForPage) {
            super(who, isForPage);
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
        Turn first = with(1, new byte[SIZE]);
        Turn second = turn(1);
        Assertions.assertEquals(OnTheWay.Room.NOW, second.enter(), "nobody knows how large it is");
        Assertions.assertFalse(second.take(new byte[6 * SIZE / 5]));
        Assertions.assertEquals(OnTheWay.Room.LATER, second.enter());
        Turn third = turn(1);
        Assertions.assertEquals(OnTheWay.Room.LATER, third.enter(), "not before the one that waits already");
        Turn other = with(2, new byte[SIZE]);
        Assertions.assertEquals(List.of(), this.woken);
        first.leave();
        Assertions.assertEquals(List.of(second, third), this.woken);
        Assertions.assertTrue(second.take(new byte[6 * SIZE / 5]));
        Assertions.assertTrue(third.take(new byte[SIZE / 2]));
        List.of(second, third, other).forEach(Turn::leave);
        Assertions.assertEquals(0, this.onTheWay.size());
        Assertions.assertEquals(0, this.onTheWay.waiting());
    }

    @Test
    void visitorsGetTheirTurnsOneAfterTheOther() {
        Turn large = with(9, new byte[60 * SIZE]);
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Turn turn = turn(i / 2);
            Assertions.assertEquals(OnTheWay.Room.LATER, turn.enter());
            turns.add(turn);
        }
        large.leave();
        Assertions.assertEquals(List.of(turns.get(0), turns.get(2), turns.get(1), turns.get(3)), this.woken);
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
        Assertions.assertTrue(turns.getFirst().take(new byte[SIZE]));
        Assertions.assertFalse(third.take(new byte[6 * SIZE / 5]));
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
        Turn first = with(1, new byte[SIZE]);
        Turn second = with(1, new byte[SIZE / 2]);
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

    /** Everybody at a school comes from one address. */
    @Test
    void whoeverTakesNothingLeavesMostToOthersAtTheSameAddress() {
        this.onTheWay.allow(1000 * SIZE);
        for (int connection = 0; connection < 5; connection++) {
            Turn turn = new Turn(1, connection, false);
            while (turn.enter() == OnTheWay.Room.NOW && turn.take(new byte[SIZE])) {
                turn = new Turn(1, connection, false);
            }
        }
        Turn other = new Turn(1, 100, false);
        Assertions.assertEquals(OnTheWay.Room.NOW, other.enter());
        Assertions.assertTrue(other.take(new byte[4 * SIZE]));
    }

    /** As behind a tunnel that says of nobody who they are. */
    @Test
    void inACrowdItTakesManyWhoTakeNothing() {
        this.onTheWay.allow(1000 * SIZE);
        for (int connection = 0; connection < 50; connection++) {
            OnTheWay.Who who = new OnTheWay.Who(1, connection, true);
            Turn turn = new Turn(who, false);
            while (turn.enter() == OnTheWay.Room.NOW && turn.take(new byte[SIZE])) {
                turn = new Turn(who, false);
            }
        }
        Turn other = new Turn(new OnTheWay.Who(1, 100, true), false);
        Assertions.assertEquals(OnTheWay.Room.NOW, other.enter());
        Assertions.assertTrue(other.take(new byte[SIZE]));
    }

    /** Or one program with many connections would hold up everybody. */
    @Test
    void aCrowdLeavesRoomForAllOthers() {
        for (int connection = 0; connection < 20_000; connection++) {
            Turn turn = new Turn(new OnTheWay.Who(1, connection, true), connection % 9 == 0);
            if (turn.enter() == OnTheWay.Room.NOW && !turn.take(new byte[SIZE / 2])) {
                turn.enter();
            }
        }
        with(2, new byte[SIZE]);
        Turn more = turn(2);
        Assertions.assertFalse(more.take(new byte[20 * SIZE]));
        Assertions.assertEquals(OnTheWay.Room.LATER, more.enter());
        Assertions.assertTrue(new Turn(2, true).take(new byte[SIZE]));
    }

    @Test
    void whatIsCutOffRefusesNobodyElseAtTheSameAddress() {
        Turn large = new Turn(1, 1, false);
        Assertions.assertTrue(large.take(new byte[6 * SIZE]));
        Turn same = new Turn(1, 1, false);
        Turn other = new Turn(1, 2, false);
        for (Turn turn : List.of(same, other)) {
            Assertions.assertFalse(turn.take(new byte[6 * SIZE]));
            Assertions.assertEquals(OnTheWay.Room.LATER, turn.enter());
        }
        this.now += OnTheWay.PATIENCE + 1;
        large.leave();
        Assertions.assertEquals(List.of(same), this.refused);
        Assertions.assertEquals(List.of(other), this.woken);
    }

    /** However many connections one program opens, each of which may count as somebody else. */
    @Test
    void allTogetherNeverGetMoreThanThereIs() {
        for (int visitor = 0; visitor < 20_000; visitor++) {
            Turn turn = turn(visitor);
            if (turn.enter() == OnTheWay.Room.NOW && !turn.take(new byte[SIZE / 2])) {
                turn.enter();
            }
        }
        long waiting = (long) this.onTheWay.waiting() * OnTheWay.EACH;
        Assertions.assertTrue(waiting <= 62.5 * SIZE, () -> waiting + " bytes for those who wait");
        Assertions.assertTrue(this.onTheWay.size() - waiting <= 50 * SIZE, () -> this.onTheWay.size() - waiting + " bytes of the map");
        Assertions.assertTrue(new Turn(-1, true).take(new byte[SIZE]), "the page comes all the same");
    }

    /** As when there is no memory for the thread that should answer. */
    @Test
    void whoeverCannotBeginMakesRoomForOthers() {
        Turn large = with(1, new byte[60 * SIZE]);
        OnTheWay.Turn broken = new OnTheWay.Turn(new OnTheWay.Who(2, 2, false), false) {
            @Override
            void goOn() {
                OnTheWayTest.this.onTheWay.leave(this);
            }

            @Override
            void tooLate() {
                Assertions.fail("it was not late");
            }
        };
        Assertions.assertEquals(OnTheWay.Room.LATER, this.onTheWay.enter(broken, true));
        Turn other = turn(3);
        Assertions.assertEquals(OnTheWay.Room.LATER, other.enter());
        large.leave();
        Assertions.assertEquals(List.of(other), this.woken);
        other.leave();
        Assertions.assertTrue(this.onTheWay.isEmpty());
    }

    @Test
    void nobodyGetsATurnAfterTheEnd() {
        Turn large = with(1, new byte[60 * SIZE]);
        Assertions.assertEquals(OnTheWay.Room.LATER, turn(2).enter());
        this.onTheWay.close();
        Assertions.assertEquals(OnTheWay.Room.NEVER, turn(3).enter());
        large.leave();
        Assertions.assertEquals(List.of(), this.woken);
    }

    /** What has to add up at any time, whatever visitors do. The same ones each time, so it cannot fail by chance. */
    @Test
    void nothingStaysAndNobodyIsForgotten() {
        for (int seed = 0; seed < 40; seed++) {
            new Crowd(seed).run();
        }
    }

    /** Visitors who come, take, take nothing, leave and give up in any order. */
    private final class Crowd {

        private static final int STEPS = 1500;

        private final Random random;
        private final int people;
        private final double slow;
        private final List<Turn> wait = new ArrayList<>();
        private final List<Turn> read = new ArrayList<>();
        private final Map<Turn, byte[]> take = new LinkedHashMap<>();
        /** What many get at once. */
        private final List<byte[]> shared;

        private Crowd(int seed) {
            this.random = new Random(seed);
            this.people = 1 + this.random.nextInt(30);
            this.slow = this.random.nextDouble();
            this.shared = List.of(new byte[3 * SIZE], new byte[SIZE], new byte[0]);
            OnTheWayTest.this.onTheWay.allow((10L + this.random.nextInt(200)) * SIZE);
        }

        private byte @NotNull [] content() {
            return this.random.nextInt(4) == 0 ? this.shared.get(this.random.nextInt(this.shared.size()))
                    : new byte[this.random.nextInt(this.random.nextInt(6) == 0 ? 20 * SIZE : SIZE / 2)];
        }

        private void run() {
            for (int step = 0; step < STEPS; step++) {
                int what = this.random.nextInt(10);
                if (what < 4) {
                    come();
                } else if (what < 7 && !this.read.isEmpty()) {
                    give(this.read.remove(this.random.nextInt(this.read.size())));
                } else if (what < 9 && !this.take.isEmpty() && this.random.nextDouble() > this.slow) {
                    end(List.copyOf(this.take.keySet()).get(this.random.nextInt(this.take.size())));
                } else if (!this.wait.isEmpty() && this.random.nextInt(4) == 0) {
                    Assertions.assertTrue(OnTheWayTest.this.onTheWay.giveUp(this.wait.remove(this.random.nextInt(this.wait.size()))));
                }
                if (this.random.nextInt(50) == 0) {
                    OnTheWayTest.this.now += OnTheWay.PATIENCE / 3;
                }
                hear();
                compare();
            }
            // Once everybody takes what they have, all others get their turn
            while (!this.read.isEmpty() || !this.take.isEmpty()) {
                List.copyOf(this.read).forEach(turn -> {
                    this.read.remove(turn);
                    give(turn);
                });
                List.copyOf(this.take.keySet()).forEach(this::end);
                hear();
            }
            compare();
            Assertions.assertEquals(List.of(), this.wait);
            Assertions.assertTrue(OnTheWayTest.this.onTheWay.isEmpty());
        }

        private void come() {
            int address = this.random.nextInt(this.people);
            Turn turn = new Turn(new OnTheWay.Who(address, this.random.nextInt(3), address % 4 == 1), this.random.nextInt(8) == 0);
            ask(turn);
        }

        private void ask(@NotNull Turn turn) {
            OnTheWay.Room room = turn.enter();
            if (room == OnTheWay.Room.NOW) {
                this.read.add(turn);
            } else if (room == OnTheWay.Room.LATER) {
                this.wait.add(turn);
            }
        }

        private void give(@NotNull Turn turn) {
            byte[] content = content();
            if (turn.take(content)) {
                this.take.put(turn, content);
            } else {
                ask(turn);
            }
        }

        private void end(@NotNull Turn turn) {
            if (this.random.nextBoolean()) {
                OnTheWayTest.this.onTheWay.goesOn(turn);
            }
            this.take.remove(turn);
            turn.leave();
        }

        /** Who got a turn, or never will. */
        private void hear() {
            for (Turn turn : OnTheWayTest.this.woken) {
                Assertions.assertTrue(this.wait.remove(turn), "only those who wait get a turn, and once");
                this.read.add(turn);
            }
            for (Turn turn : OnTheWayTest.this.refused) {
                Assertions.assertTrue(this.wait.remove(turn), "only those who wait are refused, and once");
            }
            OnTheWayTest.this.woken.clear();
            OnTheWayTest.this.refused.clear();
        }

        private void compare() {
            Set<byte[]> contents = Collections.newSetFromMap(new IdentityHashMap<>());
            contents.addAll(this.take.values());
            long size = contents.stream().mapToLong(content -> content.length).sum() + (long) OnTheWay.EACH * (this.wait.size() + this.take.size())
                    + this.read.stream().mapToLong(OnTheWay.Turn::room).sum();
            Assertions.assertEquals(size, OnTheWayTest.this.onTheWay.size());
            Assertions.assertEquals(this.wait.size(), OnTheWayTest.this.onTheWay.waiting());
            OnTheWayTest.this.onTheWay.check();
        }
    }
}
