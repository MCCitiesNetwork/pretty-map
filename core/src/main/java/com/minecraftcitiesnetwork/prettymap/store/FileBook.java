package com.minecraftcitiesnetwork.prettymap.store;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicLongArray;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which files of the map there are, with the version of each. A large world has more than a million, which as objects of their own took a hundred
 * bytes each. Here each is one number, and 8 x 8 neighbours lie together. One thread writes, and any may read or say {@link #know}.
 */
final class FileBook {

    /** Neighbours along each side that lie together. */
    private static final int BITS = 3;
    private static final int WIDE = 1 << BITS;
    private static final int IN_TILE = WIDE - 1;
    /** In a number, from below: the pieces, three flags, and the version. */
    private static final int PIECES = 15;
    private static final int WRITTEN = 1 << 4;
    private static final int WAITS = 1 << 5;
    private static final int KNOWN = 1 << 6;
    private static final int VERSION = 7;

    /**
     * @param pieces    which of the four there are, one bit each, and at least one
     * @param isWritten false while the file is being replaced, when nobody knows which version is on disk
     * @param isKnown   whether somebody may have this version already
     */
    record Entry(int pieces, int version, boolean isWritten, boolean isKnown) {
    }

    /** Gets one file after the other. */
    @FunctionalInterface
    interface Visit {

        void file(int x, int z, int pieces, int version);
    }

    /** By level and place, divided by how many lie together. 0 stands for no file. */
    private final Map<PieceStore.Key, AtomicLongArray> tiles = new ConcurrentHashMap<>();
    /** How many there are of each level. Only the thread that writes changes it. */
    private final AtomicIntegerArray counts;

    /** @param levels how many there are */
    FileBook(int levels) {
        this.counts = new AtomicIntegerArray(levels);
    }

    private static @NotNull PieceStore.Key tileOf(@NotNull PieceStore.Key file) {
        return new PieceStore.Key(file.level(), file.x() >> BITS, file.z() >> BITS);
    }

    private static int indexOf(int x, int z) {
        return (x & IN_TILE) << BITS | z & IN_TILE;
    }

    private long number(@NotNull PieceStore.Key file) {
        AtomicLongArray tile = this.tiles.get(tileOf(file));
        return tile == null ? 0 : tile.get(indexOf(file.x(), file.z()));
    }

    /** Null when there is no such file. */
    @Nullable Entry get(@NotNull PieceStore.Key file) {
        return entry(number(file));
    }

    private static @Nullable Entry entry(long number) {
        return number == 0 ? null : new Entry((int) number & PIECES, (int) (number >>> VERSION), (number & WRITTEN) != 0, (number & KNOWN) != 0);
    }

    /** The same, and notes that somebody is about to get this version. Any thread may ask. */
    @Nullable Entry know(@NotNull PieceStore.Key file) {
        AtomicLongArray tile = this.tiles.get(tileOf(file));
        return tile == null ? null : entry(tile.updateAndGet(indexOf(file.x(), file.z()), number -> number == 0 ? 0 : number | KNOWN));
    }

    boolean has(@NotNull PieceStore.Key file) {
        return number(file) != 0;
    }

    void put(@NotNull PieceStore.Key file, @NotNull Entry entry) {
        AtomicLongArray tile = this.tiles.computeIfAbsent(tileOf(file), place -> new AtomicLongArray(WIDE * WIDE));
        long number = (long) entry.version << VERSION | (entry.isKnown ? KNOWN : 0) | (entry.isWritten ? WRITTEN : 0) | entry.pieces;
        if (tile.getAndUpdate(indexOf(file.x(), file.z()), before -> number | before & WAITS) == 0) {
            this.counts.incrementAndGet(file.level());
        }
    }

    void remove(@NotNull PieceStore.Key file) {
        AtomicLongArray tile = this.tiles.get(tileOf(file));
        if (tile != null && tile.getAndSet(indexOf(file.x(), file.z()), 0) != 0) {
            this.counts.decrementAndGet(file.level());
        }
    }

    void clear() {
        this.tiles.clear();
        for (int level = 0; level < this.counts.length(); level++) {
            this.counts.set(level, 0);
        }
    }

    int size() {
        int size = 0;
        for (int level = 0; level < this.counts.length(); level++) {
            size += count(level);
        }
        return size;
    }

    int count(int level) {
        return this.counts.get(level);
    }

    /** Notes that a file waits for something, until it is taken or goes. Returns false when it did already, or is not there. */
    boolean letWait(@NotNull PieceStore.Key file) {
        AtomicLongArray tile = this.tiles.get(tileOf(file));
        long before = tile == null ? 0 : tile.getAndUpdate(indexOf(file.x(), file.z()), number -> number == 0 ? 0 : number | WAITS);
        return before != 0 && (before & WAITS) == 0;
    }

    /** Returns whether the file was waiting. It does no more. */
    boolean takeWaiting(@NotNull PieceStore.Key file) {
        AtomicLongArray tile = this.tiles.get(tileOf(file));
        return tile != null && (tile.getAndUpdate(indexOf(file.x(), file.z()), number -> number & ~WAITS) & WAITS) != 0;
    }

    /** So many of those that wait at most, in no order. */
    @NotNull List<PieceStore.Key> waiting(int most) {
        List<PieceStore.Key> found = new ArrayList<>();
        for (Map.Entry<PieceStore.Key, AtomicLongArray> tile : this.tiles.entrySet()) {
            for (int i = 0; i < WIDE * WIDE && found.size() < most; i++) {
                if ((tile.getValue().get(i) & WAITS) != 0) {
                    PieceStore.Key place = tile.getKey();
                    found.add(new PieceStore.Key(place.level(), place.x() << BITS | i >> BITS, place.z() << BITS | i & IN_TILE));
                }
            }
            if (found.size() == most) {
                break;
            }
        }
        return found;
    }

    /** All files of a level, from the west to the east, and those at the same x from the north to the south. */
    void visit(int level, @NotNull Visit visit) {
        visit(this.tiles.keySet().stream().filter(tile -> tile.level() == level)
                .sorted(Comparator.comparingInt(PieceStore.Key::x).thenComparingInt(PieceStore.Key::z)).toList(), visit);
    }

    /** The same for a square of files. Its place and how wide it is have to be multiples of 8. */
    void visit(int level, int west, int north, int wide, @NotNull Visit visit) {
        List<PieceStore.Key> tiles = new ArrayList<>();
        for (int x = west >> BITS; x < west + wide >> BITS; x++) {
            for (int z = north >> BITS; z < north + wide >> BITS; z++) {
                tiles.add(new PieceStore.Key(level, x, z));
            }
        }
        visit(tiles, visit);
    }

    /** @param tiles in the same order as the files are to come */
    private void visit(@NotNull List<PieceStore.Key> tiles, @NotNull Visit visit) {
        for (int from = 0, until; from < tiles.size(); from = until) {
            int x = tiles.get(from).x();
            until = from;
            while (until < tiles.size() && tiles.get(until).x() == x) {
                until++;
            }
            for (int i = 0; i < WIDE; i++) {
                for (PieceStore.Key place : tiles.subList(from, until)) {
                    AtomicLongArray tile = this.tiles.get(place);
                    for (int k = 0; k < WIDE && tile != null; k++) {
                        long number = tile.get(i << BITS | k);
                        if (number != 0) {
                            visit.file(x << BITS | i, place.z() << BITS | k, (int) number & PIECES, (int) (number >>> VERSION));
                        }
                    }
                }
            }
        }
    }
}
