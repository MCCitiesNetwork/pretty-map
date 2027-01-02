package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DenseTest {

    private static final int COLUMNS = Piece.WIDE * Piece.WIDE;
    private static final int HIDDEN = 65535;

    private final Dense dense = new Dense();

    /** A piece as the map has them: hills with a few layers, and things that stand on some of them. */
    static byte @NotNull [] piece(@NotNull Random random, int kinds, int tail) {
        int height = 300;
        List<Integer> table = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        List<Integer> lengths = new ArrayList<>();
        List<Integer> places = new ArrayList<>();
        int ground = 20;
        for (int i = 0; i < COLUMNS; i++) {
            ground = Math.clamp(ground + random.nextInt(5) / 4 - random.nextInt(5) / 4, 0, 200);
            // Now and then a cliff, a column with nothing at all, and one that reaches the top
            int floor = random.nextInt(50) == 0 ? random.nextInt(200) : ground;
            List<int[]> runs = new ArrayList<>();
            int left = height;
            if (floor > 0) {
                runs.add(new int[] {HIDDEN, floor});
                left -= floor;
            }
            for (int run = random.nextInt(4); run > 0; run--) {
                int length = 1 + random.nextInt(3) * random.nextInt(3);
                runs.add(new int[] {random.nextInt(3) == 0 ? random.nextInt(kinds) : run, length});
                left -= length;
            }
            runs.add(new int[] {random.nextInt(200) == 0 ? HIDDEN : 0, left});
            counts.add(runs.size());
            for (int run = 0; run < runs.size(); run++) {
                int[] one = runs.get(run);
                if (!table.contains(one[0])) {
                    table.add(one[0]);
                }
                places.add(table.indexOf(one[0]));
                if (run + 1 < runs.size()) {
                    lengths.add(one[1]);
                }
            }
        }
        ByteBuffer out = ByteBuffer.allocate(6 + 2 * (table.size() + COLUMNS + lengths.size() + places.size()) + tail)
                .order(ByteOrder.LITTLE_ENDIAN).putShort((short) 7).putShort((short) height).putShort((short) table.size());
        for (List<Integer> list : List.of(table, counts, lengths, places)) {
            list.forEach(number -> out.put((byte) (int) number));
            list.forEach(number -> out.put((byte) (number >> 8)));
        }
        for (int i = 0; i < tail; i++) {
            out.put((byte) random.nextInt());
        }
        return out.array();
    }

    static @NotNull ByteBuffer file(byte @NotNull [] @NotNull ... pieces) {
        // With something behind the end, as buffers are used again
        int size = 16 + Arrays.stream(pieces).mapToInt(piece -> piece.length).sum();
        ByteBuffer out = ByteBuffer.allocate(size + 50).order(ByteOrder.LITTLE_ENDIAN);
        Arrays.stream(pieces).forEach(piece -> out.putInt(piece.length));
        Arrays.stream(pieces).forEach(out::put);
        return out.clear().limit(size);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 60, 200, 900, 12_000})
    void whatWasShrunkComesBackAsItWas(int kinds) {
        Random random = new Random(kinds);
        for (int round = 0; round < 5; round++) {
            ByteBuffer plain = file(piece(random, kinds, 0), new byte[0], piece(random, kinds, 300), piece(random, kinds, 1));
            byte[] before = Arrays.copyOf(plain.array(), plain.limit());
            ByteBuffer small = this.dense.shrink(plain);
            Assertions.assertTrue(small.limit() < plain.limit() * 2 / 3, () -> small.limit() + " of " + plain.limit());
            Assertions.assertArrayEquals(before, Arrays.copyOf(plain.array(), plain.limit()));
            Assertions.assertEquals(plain, new Dense().widen(small));
        }
    }

    @Test
    void whatIsNoPieceStaysAsItIs() {
        byte[] cut = piece(new Random(2), 40, 0);
        ByteBuffer file = file(new byte[] {1, 0, 2, 0}, new byte[0], Arrays.copyOf(cut, cut.length - 1), new byte[20_000]);
        Assertions.assertEquals(file, this.dense.shrink(file));
        Assertions.assertEquals(file, this.dense.widen(file));
    }

    @Test
    void onlyDensePiecesAreWidened() {
        Random random = new Random(3);
        byte[] one = piece(random, 40, 0);
        byte[] other = piece(random, 40, 9);
        ByteBuffer small = this.dense.shrink(file(one, new byte[0], new byte[0], new byte[0]));
        byte[] dense = Arrays.copyOfRange(small.array(), 16, small.limit());
        Assertions.assertEquals(file(other, one, new byte[0], other), this.dense.widen(file(other, dense, new byte[0], other)));
    }
}
