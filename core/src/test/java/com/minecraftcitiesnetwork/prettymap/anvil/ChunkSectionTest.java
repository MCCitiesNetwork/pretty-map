package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ChunkSectionTest {

    private static final int BLOCKS = 4096;
    private static final int PER_LONG = 16;
    private static final String[] KINDS = {"minecraft:air", "minecraft:stone", "minecraft:gold_block"};

    @Test
    void everySingleBlockChangesTheFingerprint() {
        long[] empty = new long[BLOCKS / PER_LONG];
        long[] full = new Random(5).longs(empty.length).map(row -> row & 0x1111111111111111L).toArray();
        for (long[] before : new long[][] {empty, full}) {
            Set<Integer> known = new HashSet<>();
            known.add(new ChunkSection(0, KINDS, before).fingerprint());
            for (int block = 0; block < BLOCKS; block++) {
                long[] after = before.clone();
                after[block / PER_LONG] ^= 2L << block % PER_LONG * 4;
                Assertions.assertTrue(known.add(new ChunkSection(0, KINDS, after).fingerprint()), "block " + block);
            }
        }
    }

    /** With more kinds each block takes more bits, and all of them count. Something that changes without being seen is among them, as that goes another way. */
    @Test
    void everySingleKindChangesTheFingerprint() {
        for (int count : new int[] {16, 17, 200}) {
            String[] kinds = IntStream.range(0, count).mapToObj(i -> i == 1 ? "minecraft:cactus[age=5]" : "minecraft:some_" + i).toArray(String[]::new);
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(count - 1));
            Set<Integer> known = new HashSet<>();
            for (int kind = 0; kind < count; kind++) {
                long[] data = new long[Math.ceilDiv(BLOCKS, 64 / bits)];
                data[7] = (long) kind << bits;
                Assertions.assertTrue(known.add(new ChunkSection(0, kinds, data).fingerprint()), kind + " of " + count);
            }
        }
    }

    @Test
    void daylightChangesNothing() {
        long[] data = new long[256];
        data[0] = 1;
        String detector = "minecraft:daylight_detector";
        ChunkSection night = new ChunkSection(4, new String[] {"minecraft:air", detector}, data);
        for (int power = 0; power < 16; power++) {
            String day = detector + "[inverted=false,power=" + power + "]";
            ChunkSection now = new ChunkSection(4, new String[] {"minecraft:air", day}, data);
            Assertions.assertEquals(night.fingerprint(), now.fingerprint());
        }
        ChunkSection inverted = new ChunkSection(4, new String[] {"minecraft:air", detector + "[inverted=true,power=3]"},
                data);
        Assertions.assertEquals(detector + "[inverted=true,power=0]", inverted.kinds()[1]);
        Assertions.assertNotEquals(night.fingerprint(), inverted.fingerprint());
    }

    private static ChunkSection section(String first, String second, long[] data) {
        return new ChunkSection(4, new String[] {"minecraft:air", first, second}, data);
    }

    /** Another number for the same blocks would draw every map anew that somebody has. */
    @Test
    void theNumbersStayWhatTheyWere() {
        String[] kinds = IntStream.range(0, 25).mapToObj(i -> "minecraft:cactus[age=" + i % 16 + "]" + i).toArray(String[]::new);
        long[] data = new Random(3).longs(342).map(row -> row & 0x7bdef7bdef7bdefL).toArray();
        Assertions.assertEquals(-689_766_888, new ChunkSection(-3, kinds, data).fingerprint());
        Assertions.assertEquals(-601_737_114, new ChunkSection(5, new String[] {"minecraft:cactus[age=3]"}, null).fingerprint());
    }

    @Test
    void whatNobodySeesChangesNothing() {
        String far = "minecraft:oak_leaves[distance=6,persistent=false,waterlogged=false]";
        String near = "minecraft:oak_leaves[distance=1,persistent=true,waterlogged=false]";
        long[] data = new Random(7).longs(BLOCKS / PER_LONG).map(row -> row & 0x1111111111111111L).toArray();
        long[] other = data.clone();
        // The same block is now the third in the list instead of the second
        other[9] = other[9] & ~15L | 2;
        data[9] = data[9] & ~15L | 1;
        int before = section(far, near, data).fingerprint();
        Assertions.assertEquals(before, section(far, near, other).fingerprint());
        Assertions.assertEquals(before, section("minecraft:oak_leaves", near, data).fingerprint());
        Assertions.assertEquals(before, new ChunkSection(4, new String[] {"minecraft:air", near}, data).fingerprint());
        data[9] &= ~15L;
        Assertions.assertNotEquals(before, section(far, near, data).fingerprint());
    }

    @Test
    void everySingleBlockCountsBesideWhatNobodySees() {
        long[] before = new Random(5).longs(BLOCKS / PER_LONG).map(row -> row & 0x1111111111111111L).toArray();
        Set<Integer> known = new HashSet<>();
        known.add(section("minecraft:cactus", "minecraft:stone", before).fingerprint());
        for (int block = 0; block < BLOCKS; block++) {
            long[] after = before.clone();
            after[block / PER_LONG] ^= 2L << block % PER_LONG * 4;
            if ((after[block / PER_LONG] >>> block % PER_LONG * 4 & 15) == 3) {
                after[block / PER_LONG] ^= 1L << block % PER_LONG * 4;
            }
            Assertions.assertTrue(known.add(section("minecraft:cactus", "minecraft:stone", after).fingerprint()),
                    "block " + block);
        }
    }

    @Test
    void whatIsSeenStays() {
        for (String[] pair : new String[][] {
                {"minecraft:oak_leaves[distance=2,persistent=true,waterlogged=true]",
                    "minecraft:oak_leaves[distance=7,persistent=false,waterlogged=true]"},
                {"minecraft:oak_door[facing=west,half=upper,hinge=left,open=true,powered=true]",
                    "minecraft:oak_door[facing=west,half=upper,hinge=left,open=true,powered=false]"},
                {"minecraft:hopper[enabled=false,facing=down]", "minecraft:hopper"},
                {"minecraft:sugar_cane[age=9]", "minecraft:sugar_cane"},
                {"minecraft:farmland[moisture=3]", "minecraft:farmland"},
                {"minecraft:farmland[moisture=7]", "minecraft:farmland[moisture=7]"},
                {"minecraft:wheat[age=3]", "minecraft:wheat[age=3]"},
                {"minecraft:potted_oak_sapling", "minecraft:potted_oak_sapling"},
                {"other:oak_leaves[distance=2]", "other:oak_leaves[distance=2]"}}) {
            Assertions.assertEquals(pair[1], new ChunkSection(0, new String[] {pair[0]}, null).kinds()[0]);
        }
    }
}
