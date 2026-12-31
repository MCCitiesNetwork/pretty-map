package com.minecraftcitiesnetwork.prettymap.store;

import java.util.HashMap;
import java.util.Map;

/**
 * One height and one colour per spot of a square. Only the parts of the square where there is something take memory: a
 * small world lies somewhere in a square that is made for far larger ones.
 */
final class GroundLevel {

    private static final int BITS = 6;
    private static final int WIDE = 1 << BITS;

    private final int size;
    private final int tiles;
    private final short[][] heights;
    private final int[][] colours;
    /** What floats above a spot, by row and column. Few spots have any. */
    private final Map<Integer, Long> floating = new HashMap<>();

    /** @param size how many spots wide and long, a multiple of 64 */
    GroundLevel(int size) {
        this.size = size;
        this.tiles = size >> BITS;
        this.heights = new short[this.tiles * this.tiles][];
        this.colours = new int[this.tiles * this.tiles][];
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
        return this.floating.isEmpty() ? 0 : this.floating.getOrDefault(z * this.size + x, 0L);
    }

    /** Returns whether something else floated there before. */
    boolean setFloating(int x, int z, long floating) {
        if (floating == 0) {
            return !this.floating.isEmpty() && this.floating.remove(z * this.size + x) != null;
        }
        Long before = this.floating.put(z * this.size + x, floating);
        return before == null || before != floating;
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
