package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;

/**
 * The land from afar in plain arrays, all at once and without any code of {@link GroundMap}. What a file holds is looked up spot by spot, so it
 * says what belongs there however the land was drawn.
 */
record PlainGround(int size, int @NotNull [] heights, int @NotNull [] colours, long @NotNull [] floating) {

    private static final int WIDE = 66;

    /** As many spots wide and long as {@code steps} files of the last level, with the middle of the world in its middle. */
    static @NotNull PlainGround of(@NotNull Map<GroundMap.Place, Patch.Ground> land, int steps) {
        PlainGround all = empty(steps * GroundMap.STEP / Patch.Ground.SPOT);
        land.forEach((place, ground) -> {
            for (int i = 0; i < ground.heights().length; i++) {
                int x = place.x() * Patch.Ground.SPOTS + i % Patch.Ground.SPOTS + all.size / 2;
                int z = place.z() * Patch.Ground.SPOTS + i / Patch.Ground.SPOTS + all.size / 2;
                all.heights[z * all.size + x] = ground.heights()[i];
                all.colours[z * all.size + x] = ground.colours()[i];
                all.floating[z * all.size + x] = ground.floating()[i];
            }
        });
        return all;
    }

    private static @NotNull PlainGround empty(int size) {
        return new PlainGround(size, new int[size * size], new int[size * size], new long[size * size]);
    }

    /** What is in the files of levels 3 to 6, by their names. */
    @NotNull Map<String, byte[]> files() {
        Map<String, byte[]> files = new TreeMap<>();
        PlainGround level = this;
        for (int number = 3; number <= 6; number++) {
            int wide = level.size / 128;
            for (int i = 0; i < wide * wide; i++) {
                List<byte[]> pieces = new ArrayList<>();
                for (int k = 0; k < 4; k++) {
                    pieces.add(level.piece(i % wide * 128 + k % 2 * 64, i / wide * 128 + k / 2 * 64));
                }
                ByteBuffer head = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
                pieces.forEach(piece -> head.putInt(piece.length));
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                file.writeBytes(head.array());
                pieces.forEach(file::writeBytes);
                if (file.size() > 16) {
                    files.put(number + "/" + (i % wide - wide / 2) + "_" + (i / wide - wide / 2) + ".gz", file.toByteArray());
                }
            }
            level = level.half();
        }
        return files;
    }

    private byte @NotNull [] piece(int west, int north) {
        byte[] spots = new byte[5 * WIDE * WIDE];
        List<Integer> above = new ArrayList<>();
        boolean isLand = false;
        for (int i = 0; i < WIDE * WIDE; i++) {
            int x = west + i % WIDE - 1;
            int z = north + i / WIDE - 1;
            int at = z * this.size + x;
            if (Math.min(x, z) < 0 || Math.max(x, z) >= this.size || this.heights[at] == 0) {
                continue;
            }
            isLand |= x >= west && x < west + 64 && z >= north && z < north + 64;
            put(spots, i, WIDE * WIDE, this.heights[at], this.heights[at] >> 8, this.colours[at] >> 16, this.colours[at] >> 8, this.colours[at]);
            if (this.floating[at] != 0) {
                above.add(i);
            }
        }
        if (!isLand) {
            return new byte[0];
        }
        byte[] lists = new byte[9 * above.size()];
        for (int i = 0; i < above.size(); i++) {
            int spot = above.get(i);
            long floats = this.floating[(north + spot / WIDE - 1) * this.size + west + spot % WIDE - 1];
            int top = Floating.top(floats);
            int bottom = Floating.bottom(floats);
            int colour = Floating.colour(floats);
            put(lists, i, above.size(), spot, spot >> 8, top, top >> 8, bottom, bottom >> 8, colour >> 16, colour >> 8, colour);
        }
        byte[] all = Arrays.copyOf(spots, spots.length + lists.length);
        System.arraycopy(lists, 0, all, spots.length, lists.length);
        return all;
    }

    private static void put(byte @NotNull [] lists, int at, int length, int @NotNull ... values) {
        for (int i = 0; i < values.length; i++) {
            lists[i * length + at] = (byte) values[i];
        }
    }

    private @NotNull PlainGround half() {
        PlainGround half = empty(this.size / 2);
        for (int i = 0; i < half.heights.length; i++) {
            int first = i / half.size * 2 * this.size + i % half.size * 2;
            int[] four = {first, first + 1, first + this.size, first + this.size + 1};
            int[] there = Arrays.stream(four).filter(at -> this.heights[at] != 0).toArray();
            int height = Arrays.stream(four).map(at -> this.heights[at]).sorted().toArray()[2];
            if (height == 0) {
                continue;
            }
            half.heights[i] = height;
            for (int shift = 0; shift <= 16; shift += 8) {
                int by = shift;
                half.colours[i] |= Arrays.stream(there).map(at -> this.colours[at] >> by & 255).sum() / there.length << by;
            }
            half.floating[i] = Floating.half(this.floating[four[0]], this.floating[four[1]], this.floating[four[2]], this.floating[four[3]]);
        }
        return half;
    }
}
