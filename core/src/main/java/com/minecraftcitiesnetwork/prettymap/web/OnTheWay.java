package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows how much memory answers need that visitors have not taken yet. Otherwise somebody who asks for thousands of files and reads
 * none of them would fill the memory that the game needs.
 *
 * <p>Each address may have some of the map on the way, and after that only a small part of what is still free. So it takes many addresses that take nothing
 * until others have to wait for them. Behind one address may be a whole school, so there each connection may have only a third of what the others left: it
 * takes about ten that take nothing until the rest of the school has to wait, or fewer with a small heap. Whoever wants more waits for a turn, which takes
 * little memory, as the content is only read then. Slow visitors get all files that way, a few at a time.
 *
 * <p>A web server in front that names nobody brings a crowd. All of a crowd together get about half of what there is, so others always find some, and each
 * connection in it gets as much as a visitor with an address of their own.
 */
final class OnTheWay {

    /** What the web server itself needs for each request that waits, or whose answer does. Measured were 2.3 kB. */
    static final int EACH = 5 << 9;
    /** As long as nobody knows how large a content is. Most are smaller. */
    static final int UNKNOWN = 1 << 16;
    /** Whoever has taken nothing for so long does not get a turn any more. */
    static final long PATIENCE = TimeUnit.SECONDS.toNanos(25);

    /** What memory is needed for. Each has a part of its own, so that many who wait take nothing from others. */
    private enum Need {
        MAP(4, 3, 8),
        /** Programs ask for 100 files at once, and whoever shares one address with many, such as in a school, needs a lot of these as well. */
        WAITING(5, 5, 2),
        /** The page itself, which may have whatever is free, and a little more than that. Without it nobody could ask again. */
        PAGE(12, 12, 8);

        /** So many eighths of all may be taken. */
        private final int limit;
        /** The same for a visitor who has none of it yet. */
        private final int limitOfFirst;
        /** A visitor who has some already gets no more than one of so many parts of what stays free. */
        private final int parts;

        Need(int limit, int limitOfFirst, int parts) {
            this.limit = limit;
            this.limitOfFirst = limitOfFirst;
            this.parts = parts;
        }
    }

    private LongSupplier nanos;
    private long most;
    /** All that is on the way, and what is kept free for contents that are being read. */
    private long size;
    private final long[] sizes = new long[Need.values().length];
    /** What many get at once, such as markers, is in memory only once. */
    private final Map<byte[], Held> contents = new IdentityHashMap<>();
    private final Map<Long, Address> addresses = new HashMap<>();
    private final Map<Who, Visitor> visitors = new HashMap<>();
    /** Visitors with requests that wait. Whoever got a turn goes to the end. */
    private final Queue<Visitor> waiting = new ArrayDeque<>();
    private boolean isClosed;

    /** A content that visitors have not taken yet. */
    private static final class Held {

        private final Need need;
        /** How many answers need it. */
        private int count;

        private Held(@NotNull Need need) {
            this.need = need;
        }
    }

    /**
     * Who asks.
     *
     * @param address    see {@link VisitorLimit#numberOf}
     * @param connection another number for each one
     * @param isCrowd    whether many come from this address, and nobody knows who they are
     */
    record Who(long address, long connection, boolean isCrowd) {
    }

    /** What all who come from one address have on the way. */
    private static final class Address {

        private final boolean isCrowd;
        private final long[] sizes = new long[Need.values().length];
        private int visitors;

        private Address(boolean isCrowd) {
            this.isCrowd = isCrowd;
        }
    }

    /** What one connection has on the way. */
    private static final class Visitor {

        private final Address address;
        private final Deque<Turn> waiting = new ArrayDeque<>(0);
        private final long[] sizes = new long[Need.values().length];
        /** When they last took something, or got something to take. */
        private long tookAt;

        private Visitor(@NotNull Address address) {
            this.address = address;
        }

        private boolean isIdle() {
            return this.sizes[Need.WAITING.ordinal()] == 0 && hasNothingToTake();
        }

        private boolean hasNothingToTake() {
            return this.sizes[Need.MAP.ordinal()] == 0 && this.sizes[Need.PAGE.ordinal()] == 0;
        }
    }

    /** One request, until its visitor has the answer. */
    abstract static class Turn {

        private final Who who;
        private final Need need;
        private long expected = UNKNOWN;
        /** Null while it neither runs nor waits. */
        private @Nullable Visitor visitor;
        private boolean isWaiting;
        /** What it needs apart from its content. */
        private long room;
        private byte @Nullable [] content;
        /** Whether this was the first with its content, so that it counts for this visitor. */
        private boolean isFirst;

        Turn(@NotNull Who who, boolean isForPage) {
            this.who = who;
            this.need = isForPage ? Need.PAGE : Need.MAP;
        }

        /** How many bytes are kept for it, besides a content that it has. */
        final long room() {
            return this.room;
        }

        /** There is room now. Called with a lock, so it must not do the work itself. When that cannot even begin, it may {@link #leave} at once. */
        abstract void goOn();

        /** Its visitor takes nothing, so there will be no turn. Called with a lock as well. */
        abstract void tooLate();
    }

    enum Room {
        NOW,
        /** {@link Turn#goOn} follows. */
        LATER,
        NEVER
    }

    /** @param most how many bytes may be on the way */
    OnTheWay(long most, @NotNull LongSupplier nanos) {
        this.most = most;
        this.nanos = nanos;
    }

    /** Another limit, for tests. */
    synchronized void allow(long bytes) {
        this.most = bytes;
    }

    /** Another clock, for tests. */
    synchronized void follow(@NotNull LongSupplier nanos) {
        this.nanos = nanos;
    }

    /** How many bytes are on the way now. */
    synchronized long size() {
        return this.size;
    }

    /** How many requests wait for a turn. */
    synchronized int waiting() {
        return this.waiting.stream().mapToInt(visitor -> visitor.waiting.size()).sum();
    }

    /** Whether nobody is left, for tests. */
    synchronized boolean isEmpty() {
        return this.size == 0 && this.visitors.isEmpty() && this.addresses.isEmpty() && this.contents.isEmpty() && this.waiting.isEmpty();
    }

    /** Whether all that is counted for visitors is counted for their addresses and for everybody as well, for tests. */
    synchronized void check() {
        for (int need = 0; need < this.sizes.length; need++) {
            int kind = need;
            Map<Address, Long> sums = new IdentityHashMap<>();
            this.visitors.values().forEach(visitor -> sums.merge(visitor.address, visitor.sizes[kind], Long::sum));
            boolean isRight = this.visitors.values().stream().allMatch(visitor -> visitor.sizes[kind] >= 0)
                    && this.addresses.values().stream().allMatch(address -> address.sizes[kind] == sums.getOrDefault(address, 0L))
                    // What somebody brought and others still have counts for nobody any more
                    && sums.values().stream().mapToLong(Long::longValue).sum() <= this.sizes[kind];
            if (!isRight) {
                throw new IllegalStateException("Wrong sums of " + Need.values()[kind]);
            }
        }
        if (Arrays.stream(this.sizes).sum() != this.size) {
            throw new IllegalStateException("The parts are not the whole");
        }
    }

    private boolean fits(@NotNull Visitor visitor, @NotNull Need need, long more) {
        long all = this.sizes[need.ordinal()];
        long mine = visitor.address.sizes[need.ordinal()];
        long own = visitor.sizes[need.ordinal()];
        long after = (need == Need.PAGE ? this.size : all) + more;
        long free = this.most * need.limit / 8 - after;
        boolean isCrowd = visitor.address.isCrowd;
        long share = isCrowd ? free : free / need.parts;
        // Whoever has something already leaves twice as much to others at the same address, and in a crowd as much as if it had one of its own
        long parts = isCrowd ? 3 * need.parts : 3;
        return mine + more <= share && (need != Need.MAP || own == 0 || own + more <= (share - mine + own) / parts)
                || mine == 0 && after <= this.most * need.limitOfFirst / 8
                // Something very large gets its turn as well, once there is nothing else
                || all == 0;
    }

    /**
     * Asks for room before the content is there.
     *
     * @param mayWait whether it can come later. Whoever waits has to call {@link #giveUp} when nobody needs the answer any more
     */
    synchronized @NotNull Room enter(@NotNull Turn turn, boolean mayWait) {
        Visitor visitor = visitor(turn);
        boolean isAgain = turn.expected != UNKNOWN;
        if ((visitor.waiting.isEmpty() || isAgain) && fits(visitor, turn.need, EACH + turn.expected)) {
            count(turn, visitor, turn.need, EACH + turn.expected);
            return Room.NOW;
        }
        if (!mayWait || this.isClosed || !fits(visitor, Need.WAITING, EACH)) {
            forgetIfIdle(turn, visitor);
            return Room.NEVER;
        }
        turn.isWaiting = true;
        count(turn, visitor, Need.WAITING, EACH);
        if (visitor.waiting.isEmpty()) {
            this.waiting.add(visitor);
        }
        if (isAgain) {
            visitor.waiting.addFirst(turn);
        } else {
            visitor.waiting.addLast(turn);
        }
        return Room.LATER;
    }

    /**
     * Now the content is there. {@link #leave} has to follow.
     *
     * @return whether there is room for it. If not, it has to {@link #enter} again, which knows the size then
     */
    synchronized boolean take(@NotNull Turn turn, byte @NotNull [] content) {
        Visitor visitor = visitor(turn);
        long kept = turn.room;
        if (turn.visitor != null) {
            end(turn, visitor);
        }
        boolean isFirst = !this.contents.containsKey(content);
        long more = EACH + (isFirst ? content.length : 0);
        // What was kept free for it counts, also when others came meanwhile. Or several could take it from each other for ever, and read their files again each time
        boolean isRoom = more <= kept || fits(visitor, turn.need, more);
        if (isRoom) {
            count(turn, visitor, turn.need, EACH);
            turn.content = content;
            turn.isFirst = isFirst;
            this.contents.computeIfAbsent(content, same -> new Held(turn.need)).count++;
            if (isFirst) {
                add(visitor, turn.need, content.length);
            }
        } else {
            turn.expected = content.length;
            forgetIfIdle(turn, visitor);
        }
        wake();
        return isRoom;
    }

    /** The visitor has taken all or some of it. Without that nobody waits for them after a while. */
    synchronized void goesOn(@NotNull Turn turn) {
        if (turn.visitor != null) {
            turn.visitor.tookAt = this.nanos.getAsLong();
        }
    }

    /** The visitor has it, or never will. */
    synchronized void leave(@NotNull Turn turn) {
        Visitor visitor = turn.visitor;
        if (visitor != null && !giveUp(turn)) {
            // Others get the room. Nobody may ever say that a connection with waiting requests has ended, so they cannot stay until then
            if (!this.isClosed && isStill(visitor) && this.waiting.remove(visitor)) {
                refuse(visitor);
            }
            end(turn, visitor);
            forgetIfIdle(turn, visitor);
            wake();
        }
    }

    /** @return whether it was still waiting, so that nobody else answers it */
    synchronized boolean giveUp(@NotNull Turn turn) {
        Visitor visitor = turn.visitor;
        if (visitor == null || !turn.isWaiting) {
            return false;
        }
        visitor.waiting.remove(turn);
        if (visitor.waiting.isEmpty()) {
            this.waiting.remove(visitor);
        }
        waitsNoMore(turn, visitor);
        turn.visitor = null;
        forgetIfIdle(turn, visitor);
        wake();
        return true;
    }

    /** Whether it waits for somebody who takes nothing. */
    synchronized boolean isInVain(@NotNull Turn turn) {
        return turn.isWaiting && turn.visitor != null && isStill(turn.visitor);
    }

    private void waitsNoMore(@NotNull Turn turn, @NotNull Visitor visitor) {
        turn.isWaiting = false;
        count(turn, visitor, Need.WAITING, -EACH);
    }

    /** All that waits for this visitor. */
    private void refuse(@NotNull Visitor visitor) {
        while (!visitor.waiting.isEmpty()) {
            Turn turn = visitor.waiting.removeFirst();
            waitsNoMore(turn, visitor);
            turn.visitor = null;
            turn.tooLate();
        }
    }

    private boolean isStill(@NotNull Visitor visitor) {
        return this.nanos.getAsLong() - visitor.tookAt > PATIENCE;
    }

    /** Nobody gets a turn any more. */
    synchronized void close() {
        this.isClosed = true;
    }

    private @NotNull Visitor visitor(@NotNull Turn turn) {
        return this.visitors.computeIfAbsent(turn.who, who -> {
            Visitor visitor = new Visitor(this.addresses.computeIfAbsent(who.address, number -> new Address(who.isCrowd)));
            visitor.address.visitors++;
            visitor.tookAt = this.nanos.getAsLong();
            return visitor;
        });
    }

    private void forgetIfIdle(@NotNull Turn turn, @NotNull Visitor visitor) {
        if (visitor.isIdle() && this.visitors.remove(turn.who, visitor) && --visitor.address.visitors == 0) {
            this.addresses.remove(turn.who.address);
        }
    }

    private void count(@NotNull Turn turn, @NotNull Visitor visitor, @NotNull Need need, long more) {
        turn.visitor = visitor;
        turn.room += more;
        add(visitor, need, more);
    }

    private void add(@NotNull Visitor visitor, @NotNull Need need, long more) {
        if (need != Need.WAITING && visitor.hasNothingToTake()) {
            visitor.tookAt = this.nanos.getAsLong();
        }
        visitor.sizes[need.ordinal()] += more;
        visitor.address.sizes[need.ordinal()] += more;
        this.sizes[need.ordinal()] += more;
        this.size += more;
    }

    private void end(@NotNull Turn turn, @NotNull Visitor visitor) {
        count(turn, visitor, turn.need, -turn.room);
        byte[] content = turn.content;
        if (content != null) {
            if (turn.isFirst) {
                visitor.sizes[turn.need.ordinal()] -= content.length;
                visitor.address.sizes[turn.need.ordinal()] -= content.length;
            }
            Held held = this.contents.get(content);
            if (--held.count == 0) {
                this.contents.remove(content);
                this.sizes[held.need.ordinal()] -= content.length;
                this.size -= content.length;
            }
        }
        turn.content = null;
        turn.visitor = null;
    }

    /** Gives turns to those who wait, to each visitor one after the other. */
    private void wake() {
        boolean isAny = !this.isClosed;
        while (isAny) {
            isAny = false;
            // Whoever leaves at once wakes others, and then fewer are left here
            for (int left = this.waiting.size(); left > 0 && !this.waiting.isEmpty(); left--) {
                Visitor visitor = this.waiting.remove();
                if (isStill(visitor) && !visitor.hasNothingToTake()) {
                    refuse(visitor);
                    continue;
                }
                Turn turn = visitor.waiting.getFirst();
                long more = EACH + turn.expected;
                if (fits(visitor, turn.need, more)) {
                    visitor.waiting.removeFirst();
                    waitsNoMore(turn, visitor);
                    count(turn, visitor, turn.need, more);
                    turn.goOn();
                    isAny = true;
                }
                if (!visitor.waiting.isEmpty()) {
                    this.waiting.add(visitor);
                }
            }
        }
    }
}
