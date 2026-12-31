package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the files in tops/ hold, and rough.gz for larger spots: how high everything reaches at each spot, and then how high
 * the ground around it is. Both are halved to fit into a byte. All of it is in memory, as plugins may ask for thousands of heights in one tick, but
 * packed ({@link PackedTops}). One thread writes, and any may read: what is packed never changes, so nobody sees half of a change.
 */
final class GroundTops {

    static final int WIDE = PackedTops.WIDE;
    /** The bytes of a place: all roofs, and then the ground. */
    static final int BYTES = 2 * PackedTops.SPOTS;
    /** So many spots of the exact heights are one of rough.gz, to each side. */
    private static final int ROUGH = WIDE / PackedTops.BLOCKS;

    private final int size;
    private final int wide;
    /** Null where there is nothing. */
    private final AtomicReferenceArray<byte @Nullable []> places;
    private final PackedTops packer = new PackedTops();

    /** @param size how many spots wide and long, a multiple of 64 */
    GroundTops(int size) {
        this.size = size;
        this.wide = size / WIDE;
        this.places = new AtomicReferenceArray<>(this.wide * this.wide);
    }

    private byte @Nullable [] placeAt(int x, int z) {
        return x >= 0 && z >= 0 && x < this.size && z < this.size ? this.places.getAcquire(z / WIDE * this.wide + x / WIDE) : null;
    }

    /** Has all heights of a place from now on: 64 x 64 roofs, and then as much ground. */
    void put(int x, int z, byte @NotNull [] heights) {
        this.places.setRelease(z * this.wide + x, this.packer.pack(heights));
    }

    /** Writes both heights of a place into an array. Where there is no map, all of them are 0. */
    void read(int x, int z, byte @NotNull [] into, int offset) {
        byte[] place = x >= 0 && z >= 0 && x < this.wide && z < this.wide ? this.places.getAcquire(z * this.wide + x) : null;
        if (place == null) {
            Arrays.fill(into, offset, offset + BYTES, (byte) 0);
        } else {
            PackedTops.unpack(place, into, offset);
        }
    }

    /** For each 8 x 8 spots the highest of all, and then the lowest ground. */
    void writeRoughTo(@NotNull OutputStream out) throws IOException {
        int wide = this.size / ROUGH;
        byte[] rough = new byte[wide * wide * 2];
        for (int i = 0; i < this.places.length(); i++) {
            byte[] place = this.places.getAcquire(i);
            int corner = i / this.wide * PackedTops.BLOCKS * wide + i % this.wide * PackedTops.BLOCKS;
            for (int block = 0; block < PackedTops.BLOCKS * PackedTops.BLOCKS && place != null; block++) {
                int at = corner + block / PackedTops.BLOCKS * wide + block % PackedTops.BLOCKS;
                rough[at] = (byte) PackedTops.highest(place, block);
                rough[wide * wide + at] = (byte) PackedTops.lowest(place, block);
            }
        }
        out.write(rough);
    }

    /** Half of how high everything reaches at a spot, and 0 where there is nothing or no map. */
    int highestAt(int x, int z) {
        byte[] place = placeAt(x, z);
        return place == null ? 0 : PackedTops.roofAt(place, x % WIDE, z % WIDE);
    }

    /** The same, and 256 times half of how high the ground around the spot is. Both are from the same moment. */
    int bothAt(int x, int z) {
        byte[] place = placeAt(x, z);
        return place == null ? 0 : PackedTops.roofAt(place, x % WIDE, z % WIDE) | PackedTops.groundAt(place, x % WIDE, z % WIDE) << 8;
    }
}
