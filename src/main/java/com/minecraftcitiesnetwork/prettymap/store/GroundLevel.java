package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

/**
 * One height and one colour per spot of a square. Only the parts of the square where there is something take memory: a
 * small world lies somewhere in a square that is made for far larger ones. With a {@link Source} only some of them are in
 * memory, and the others come back from there when somebody asks. What was changed stays until {@link #written}.
 */
final class GroundLevel {

    private static final int BITS = 6;
    private static final int WIDE = 1 << BITS;

    /** What floats above the spots of a tile, in the order of those. A large map has millions, so each takes only ten bytes. */
    private static final class Above {

        private char[] spots = new char[4];
        private long[] floating = new long[4];
        private int count;

        /** Where a spot is, or where it would come, as {@link Arrays#binarySearch} says it. */
        private int find(int spot) {
            return Arrays.binarySearch(this.spots, 0, this.count, (char) spot);
        }

        private void insert(int at, int spot, long what) {
            if (this.count == this.spots.length) {
                int room = Math.min(WIDE * WIDE, this.count + this.count / 4 + 4);
                this.spots = Arrays.copyOf(this.spots, room);
                this.floating = Arrays.copyOf(this.floating, room);
            }
            System.arraycopy(this.spots, at, this.spots, at + 1, this.count - at);
            System.arraycopy(this.floating, at, this.floating, at + 1, this.count - at);
            this.spots[at] = (char) spot;
            this.floating[at] = what;
            this.count++;
        }

        private void remove(int at) {
            this.count--;
            System.arraycopy(this.spots, at + 1, this.spots, at, this.count - at);
            System.arraycopy(this.floating, at + 1, this.floating, at, this.count - at);
        }
    }

    /** Where a square of 2 x 2 tiles comes from, as many as one file holds. */
    interface Source {

        /** Whether there is anything to read, which has to be quick: all new land asks. */
        boolean holds(int squareX, int squareZ);

        /** Sets what is there. */
        void read(int squareX, int squareZ) throws IOException;
    }

    private static final int AWAY = 0;
    private static final int HERE = 1;
    /** Different from what the source has. */
    private static final int CHANGED = 2;

    private final int size;
    private final int tiles;
    private final @Nullable Source source;
    private final int most;
    /** For each square one of the three above. Null without a source. */
    private final byte @Nullable [] states;
    /** The squares that take memory, those that came first at the front. */
    private final Deque<Integer> here = new ArrayDeque<>();
    private boolean isReading;
    private final short[][] heights;
    private final int[][] colours;
    /** Few tiles have any. */
    private final Above[] above;

    /** @param size how many spots wide and long, a multiple of 64 */
    GroundLevel(int size) {
        this(size, null, 0);
    }

    /** @param most how many squares of 2 x 2 tiles may be in memory, besides those that were changed */
    GroundLevel(int size, @Nullable Source source, int most) {
        this.size = size;
        this.tiles = size >> BITS;
        this.source = source;
        this.most = most;
        this.states = source == null ? null : new byte[this.tiles / 2 * (this.tiles / 2)];
        this.heights = new short[this.tiles * this.tiles][];
        this.colours = new int[this.tiles * this.tiles][];
        this.above = new Above[this.tiles * this.tiles];
    }

    int size() {
        return this.size;
    }

    private int square(int x, int z) {
        return (z >> BITS + 1) * (this.tiles / 2) + (x >> BITS + 1);
    }

    /** Has to be asked wherever a tile seems to be empty. */
    private void bring(int x, int z) {
        if (this.states == null || this.states[square(x, z)] != AWAY) {
            return;
        }
        int square = square(x, z);
        this.states[square] = HERE;
        int squareX = x >> BITS + 1;
        int squareZ = z >> BITS + 1;
        if (!this.source.holds(squareX, squareZ)) {
            return;
        }
        this.isReading = true;
        try {
            this.source.read(squareX, squareZ);
        } catch (IOException ex) {
            // Or it would pass for empty land
            forget(square);
            throw new UncheckedIOException(ex);
        } finally {
            this.isReading = false;
        }
        // Not this one, as somebody is about to look at it
        makeRoom(square);
    }

    /** Has all of a place here, so that changing it cannot fail halfway. */
    void bring(int x, int z, int wide, int deep) throws IOException {
        try {
            for (int k = z >> BITS + 1; k <= z + deep - 1 >> BITS + 1; k++) {
                for (int i = x >> BITS + 1; i <= x + wide - 1 >> BITS + 1; i++) {
                    bring(i << BITS + 1, k << BITS + 1);
                }
            }
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }

    private void makeRoom(int except) {
        for (int left = this.here.size(); left > 0 && this.here.size() > this.most; left--) {
            int square = this.here.poll();
            if (square == except || this.states[square] == CHANGED) {
                this.here.add(square);
            } else {
                forget(square);
            }
        }
    }

    private void forget(int square) {
        this.here.remove(square);
        this.states[square] = AWAY;
        int first = square / (this.tiles / 2) * 2 * this.tiles + square % (this.tiles / 2) * 2;
        for (int tile : new int[] {first, first + 1, first + this.tiles, first + this.tiles + 1}) {
            this.heights[tile] = null;
            this.colours[tile] = null;
            this.above[tile] = null;
        }
    }

    /** The source has all that is here now. */
    void written() {
        for (int square : this.here) {
            this.states[square] = HERE;
        }
        makeRoom(-1);
    }

    /** How many squares take memory. */
    int squaresHere() {
        return this.here.size();
    }

    private void noteChange(int x, int z) {
        if (this.states != null && !this.isReading) {
            this.states[square(x, z)] = CHANGED;
        }
    }

    /** Before anything is put into a tile. */
    private void makeTile(int x, int z) {
        int tile = tile(x, z);
        if (this.heights[tile] != null) {
            return;
        }
        if (this.states != null && !this.here.contains(square(x, z))) {
            this.here.add(square(x, z));
        }
        this.heights[tile] = new short[WIDE * WIDE];
        this.colours[tile] = new int[WIDE * WIDE];
    }

    /** 0 where there is nothing. */
    int height(int x, int z) {
        if (this.heights[tile(x, z)] == null) {
            bring(x, z);
        }
        short[] tile = this.heights[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    int colour(int x, int z) {
        if (this.colours[tile(x, z)] == null) {
            bring(x, z);
        }
        int[] tile = this.colours[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    /** As {@link com.minecraftcitiesnetwork.prettymap.city.Floating} packs it, or 0. */
    long floating(int x, int z) {
        if (this.above[tile(x, z)] == null) {
            bring(x, z);
        }
        Above above = this.above[tile(x, z)];
        int at = above == null ? -1 : above.find(spot(x, z));
        return at < 0 ? 0 : above.floating[at];
    }

    /** Returns whether something else floated there before. */
    boolean setFloating(int x, int z, long floating) {
        if (floating(x, z) == floating) {
            return false;
        }
        makeTile(x, z);
        noteChange(x, z);
        int tile = tile(x, z);
        Above above = this.above[tile];
        int at = above == null ? -1 : above.find(spot(x, z));
        if (at < 0) {
            if (above == null) {
                above = new Above();
                this.above[tile] = above;
            }
            above.insert(-at - 1, spot(x, z), floating);
        } else if (floating != 0) {
            above.floating[at] = floating;
        } else {
            above.remove(at);
            if (above.count == 0) {
                this.above[tile] = null;
            }
        }
        return true;
    }

    /** Returns whether the spot was different before. */
    boolean set(int x, int z, int height, int colour) {
        if (height(x, z) == height && colour(x, z) == colour) {
            return false;
        }
        makeTile(x, z);
        noteChange(x, z);
        int tile = tile(x, z);
        this.heights[tile][spot(x, z)] = (short) height;
        this.colours[tile][spot(x, z)] = colour;
        return true;
    }

    private int tile(int x, int z) {
        return (z >> BITS) * this.tiles + (x >> BITS);
    }

    private static int spot(int x, int z) {
        return (z & WIDE - 1) << BITS | x & WIDE - 1;
    }
}
