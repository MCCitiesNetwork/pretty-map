package com.minecraftcitiesnetwork.prettymap.towny;

import java.util.Arrays;
import java.util.Collection;
import org.jetbrains.annotations.NotNull;

/** Town blocks of one world, in their order from west to east and then from north to south. Each is there once. */
final class Blocks {

    static final Blocks NONE = new Blocks(new long[0]);
    private static final int HALF = 32;

    private final long[] sorted;

    private Blocks(long @NotNull [] sorted) {
        this.sorted = sorted;
    }

    static @NotNull Blocks of(long... blocks) {
        return new Blocks(Arrays.stream(blocks).sorted().distinct().toArray());
    }

    static @NotNull Blocks together(@NotNull Collection<Blocks> parts) {
        return of(parts.stream().flatMapToLong(part -> Arrays.stream(part.sorted)).toArray());
    }

    /** One number for the x and z of a town block. */
    static long at(int x, int z) {
        // So that blocks north of the middle come before those south of it
        return (long) x << HALF | (z ^ Integer.MIN_VALUE) & 0xFFFF_FFFFL;
    }

    static int x(long block) {
        return (int) (block >> HALF);
    }

    static int z(long block) {
        return (int) block ^ Integer.MIN_VALUE;
    }

    int count() {
        return this.sorted.length;
    }

    long get(int number) {
        return this.sorted[number];
    }

    /** Its place in the order, or less than 0. */
    int find(int x, int z) {
        return Arrays.binarySearch(this.sorted, at(x, z));
    }

    boolean has(int x, int z) {
        return find(x, z) >= 0;
    }

    boolean has(long block) {
        return Arrays.binarySearch(this.sorted, block) >= 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Blocks blocks && Arrays.equals(this.sorted, blocks.sorted);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(this.sorted);
    }
}
