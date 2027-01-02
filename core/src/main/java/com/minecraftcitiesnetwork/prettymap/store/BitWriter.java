package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Writes numbers of any count of bits, the lowest bit first, as gzip has them. */
final class BitWriter {

    private byte[] bytes = new byte[1 << 15];
    private int size;
    /** Bits that do not fill a byte yet. */
    private long held;
    private int count;

    void clear() {
        this.size = 0;
        this.held = 0;
        this.count = 0;
    }

    void put(int number, int bits) {
        this.held |= (number & 0xffffffffL) << this.count;
        this.count += bits;
        while (this.count >= Byte.SIZE) {
            if (this.size == this.bytes.length) {
                this.bytes = Arrays.copyOf(this.bytes, this.size * 2);
            }
            this.bytes[this.size++] = (byte) this.held;
            this.held >>>= Byte.SIZE;
            this.count -= Byte.SIZE;
        }
    }

    /** Fills the last byte with zeros. */
    void fillByte() {
        put(0, (Byte.SIZE - this.count) % Byte.SIZE);
    }

    byte @NotNull [] toBytes() {
        return Arrays.copyOf(this.bytes, this.size);
    }
}
