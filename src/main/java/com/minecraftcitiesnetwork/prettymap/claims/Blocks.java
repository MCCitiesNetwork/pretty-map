package com.minecraftcitiesnetwork.prettymap.claims;

import java.util.Arrays;
import java.util.Collection;
import org.jetbrains.annotations.NotNull;

/**
 * Squares of land in one world that people claim as a whole, such as chunks or the town blocks of Towny. They are in their order
 * from west to east and then from north to south, and each is there once. For modules.
 */
public final class Blocks {

    private static final int HALF = 32;

    private final long[] sorted;

    private Blocks(long @NotNull [] sorted) {
        this.sorted = sorted;
    }

    public static @NotNull Blocks of(long... blocks) {
        return sort(blocks.clone());
    }

    public static @NotNull Blocks together(@NotNull Collection<Blocks> parts) {
        long[] all = new long[parts.stream().mapToInt(Blocks::count).sum()];
        int count = 0;
        for (Blocks part : parts) {
            System.arraycopy(part.sorted, 0, all, count, part.count());
            count += part.count();
        }
        return sort(all);
    }

    /** Without streams, as they make an object of each block, and some land is looked at again and again. */
    private static @NotNull Blocks sort(long @NotNull [] blocks) {
        Arrays.sort(blocks);
        int count = 0;
        for (long block : blocks) {
            if (count == 0 || blocks[count - 1] != block) {
                blocks[count++] = block;
            }
        }
        return new Blocks(count == blocks.length ? blocks : Arrays.copyOf(blocks, count));
    }

    /** One number for the x and z of a square. */
    public static long at(int x, int z) {
        // So that blocks north of the middle come before those south of it
        return (long) x << HALF | (z ^ Integer.MIN_VALUE) & 0xFFFF_FFFFL;
    }

    public static int x(long block) {
        return (int) (block >> HALF);
    }

    public static int z(long block) {
        return (int) block ^ Integer.MIN_VALUE;
    }

    public int count() {
        return this.sorted.length;
    }

    public long get(int number) {
        return this.sorted[number];
    }

    /** Its place in the order, or less than 0. */
    public int find(int x, int z) {
        return Arrays.binarySearch(this.sorted, at(x, z));
    }

    public boolean has(int x, int z) {
        return find(x, z) >= 0;
    }

    public boolean has(long block) {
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
