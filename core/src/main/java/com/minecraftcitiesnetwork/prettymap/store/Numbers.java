package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Numbers things from 0 in the order they are met. A map without objects, as a piece has a hundred thousand runs. */
final class Numbers {

    private static final int MIX = 0x9e3779b1;

    private int[] keys = new int[1 << 10];
    private int size;
    /** One more than the number of the key that belongs there, or one of the next places. Twice as long as the keys. */
    private int[] slots = new int[1 << 11];

    void clear() {
        this.size = 0;
        Arrays.fill(this.slots, 0);
    }

    int size() {
        return this.size;
    }

    int key(int number) {
        return this.keys[number];
    }

    /** The number of a key, which is a new one when it was not met before. */
    int of(int key) {
        int slot = slot(key);
        if (this.slots[slot] == 0) {
            if (this.size == this.keys.length) {
                grow();
                slot = slot(key);
            }
            this.keys[this.size++] = key;
            this.slots[slot] = this.size;
        }
        return this.slots[slot] - 1;
    }

    private int slot(int key) {
        int slot = key * MIX >>> 1 + Integer.numberOfLeadingZeros(this.slots.length);
        while (this.slots[slot] != 0 && this.keys[this.slots[slot] - 1] != key) {
            slot = slot + 1 & this.slots.length - 1;
        }
        return slot;
    }

    private void grow() {
        this.keys = Arrays.copyOf(this.keys, this.size * 2);
        this.slots = new int[this.size * 4];
        for (int i = 0; i < this.size; i++) {
            this.slots[slot(this.keys[i])] = i + 1;
        }
    }

    /** All keys, those first whose numbers come most often in a list, and the lower one first among equals. */
    int @NotNull [] oftenFirst(int @NotNull [] numbers, int count) {
        long[] order = new long[this.size];
        for (int i = 0; i < this.size; i++) {
            order[i] = (long) count << Integer.SIZE | this.keys[i];
        }
        for (int i = 0; i < count; i++) {
            order[numbers[i]] -= 1L << Integer.SIZE;
        }
        Arrays.sort(order);
        return Arrays.stream(order).mapToInt(key -> (int) key).toArray();
    }
}
