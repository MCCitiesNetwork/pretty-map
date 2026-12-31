package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;

/**
 * One height and one colour per spot of a square. Only the parts of the square where there is something take memory: a
 * small world lies somewhere in a square that is made for far larger ones.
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

    private final int size;
    private final int tiles;
    private final short[][] heights;
    private final int[][] colours;
    /** Few tiles have any. */
    private final Above[] above;

    /** @param size how many spots wide and long, a multiple of 64 */
    GroundLevel(int size) {
        this.size = size;
        this.tiles = size >> BITS;
        this.heights = new short[this.tiles * this.tiles][];
        this.colours = new int[this.tiles * this.tiles][];
        this.above = new Above[this.tiles * this.tiles];
    }

    int size() {
        return this.size;
    }

    /** 0 where there is nothing. */
    int height(int x, int z) {
        short[] tile = this.heights[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    int colour(int x, int z) {
        int[] tile = this.colours[tile(x, z)];
        return tile == null ? 0 : tile[spot(x, z)];
    }

    /** As {@link com.minecraftcitiesnetwork.prettymap.city.Floating} packs it, or 0. */
    long floating(int x, int z) {
        Above above = this.above[tile(x, z)];
        int at = above == null ? -1 : above.find(spot(x, z));
        return at < 0 ? 0 : above.floating[at];
    }

    /** Returns whether something else floated there before. */
    boolean setFloating(int x, int z, long floating) {
        int tile = tile(x, z);
        Above above = this.above[tile];
        int at = above == null ? -1 : above.find(spot(x, z));
        if (at < 0) {
            if (floating != 0) {
                if (above == null) {
                    above = new Above();
                    this.above[tile] = above;
                }
                above.insert(-at - 1, spot(x, z), floating);
            }
            return floating != 0;
        }
        boolean isOther = above.floating[at] != floating;
        if (floating != 0) {
            above.floating[at] = floating;
        } else {
            above.remove(at);
            if (above.count == 0) {
                this.above[tile] = null;
            }
        }
        return isOther;
    }

    /** Returns whether the spot was different before. */
    boolean set(int x, int z, int height, int colour) {
        if (height(x, z) == height && colour(x, z) == colour) {
            return false;
        }
        int tile = tile(x, z);
        if (this.heights[tile] == null) {
            this.heights[tile] = new short[WIDE * WIDE];
            this.colours[tile] = new int[WIDE * WIDE];
        }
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
