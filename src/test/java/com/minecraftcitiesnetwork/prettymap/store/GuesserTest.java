package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class GuesserTest {

    private static final int WIDE = 130;
    private static final int PIECE = 66;

    private final Guesser guesser = new Guesser();
    private final Random random = new Random(Long.getLong("prettymap.seed", 7));

    /**
     * Four pieces of one land, so that their edges repeat what their neighbours hold, as those of a map do.
     *
     * @param calm one of so many columns is not like the one beside it
     * @param most how many things may stand on top of each other
     */
    static @NotNull ByteBuffer land(@NotNull Random random, int kinds, int calm, int most) {
        int[][] columns = new int[WIDE * WIDE][];
        for (int i = 0; i < columns.length; i++) {
            if (random.nextInt(calm) > 0 && i > WIDE) {
                columns[i] = columns[i - (random.nextBoolean() ? 1 : WIDE)];
            } else {
                columns[i] = new int[2 * random.nextInt(most)];
                for (int run = 0; run < columns[i].length; run += 2) {
                    columns[i][run] = random.nextInt(9) == 0 ? 65535 : random.nextInt(random.nextInt(4) == 0 ? kinds : 5);
                    columns[i][run + 1] = 1 + random.nextInt(4) * random.nextInt(4);
                }
            }
        }
        byte[][] pieces = new byte[4][];
        for (int piece = 0; piece < 4; piece++) {
            // Each begins somewhere else, and some have biomes
            int lowest = 3 * piece;
            Runs runs = new Runs();
            runs.lowest = 40 - lowest;
            runs.height = 10 * most + 10 + lowest + random.nextInt(9);
            int used = 0;
            for (int i = 0; i < Runs.COLUMNS; i++) {
                runs.starts[i] = used;
                runs.reserve(used + runs.height);
                int left = runs.height;
                int[] column = columns[((piece >> 1) * (PIECE - 2) + i / PIECE) * WIDE + (piece & 1) * (PIECE - 2) + i % PIECE];
                int kind = 65535;
                // Below all of them it is hidden
                int length = lowest;
                for (int run = 0; run <= column.length; run += 2) {
                    int next = run < column.length ? column[run] : 0;
                    if (next != kind) {
                        used = add(runs, used, kind, length);
                        left -= length;
                        length = 0;
                        kind = next;
                    }
                    length += run < column.length ? column[run + 1] : 0;
                }
                used = add(runs, used, 0, left);
            }
            runs.starts[Runs.COLUMNS] = used;
            byte[] out = new byte[runs.mostPlain() + 300];
            int end = runs.writePlain(out, 0);
            int rest = piece == 2 ? 0 : random.nextInt(300);
            for (int i = 0; i < rest; i++) {
                out[end + i] = (byte) random.nextInt();
            }
            pieces[piece] = Arrays.copyOf(out, end + rest);
        }
        return DenseTest.file(pieces);
    }

    private static int add(@NotNull Runs runs, int used, int kind, int length) {
        if (length == 0) {
            return used;
        }
        runs.kinds[used] = (char) kind;
        runs.lengths[used] = (char) length;
        return used + 1;
    }

    private byte @NotNull [] pack(@NotNull ByteBuffer plain) throws IOException {
        byte[] before = Arrays.copyOf(plain.array(), plain.limit());
        byte[] file = this.guesser.pack(plain);
        Assertions.assertNotNull(file, "it comes back as it was");
        Assertions.assertArrayEquals(before, Arrays.copyOf(plain.array(), plain.limit()), "nobody changed it");
        return file;
    }

    @Test
    void whatWasGuessedComesBackAsItWas() throws IOException {
        // Few kinds and many: more than have a number of their own
        for (int kinds : new int[] {2, 40, 250, 900, 60_000}) {
            ByteBuffer plain = land(this.random, kinds, 8, 40);
            byte[] file = pack(plain);
            Assertions.assertTrue(Guesser.isGuessed(file));
            // By another one, which has not seen anything yet
            Assertions.assertEquals(plain, new Guesser().unpack(file, ByteBuffer.allocate(0)), () -> kinds + " kinds");
        }
    }

    @Test
    void piecesMayBeMissing() throws IOException {
        ByteBuffer all = land(this.random, 40, 8, 20);
        byte[][] pieces = new byte[4][];
        for (int i = 0, from = 16; i < 4; i++) {
            pieces[i] = Arrays.copyOfRange(all.array(), from, from += all.getInt(i * 4));
        }
        for (int there = 1; there < 16; there++) {
            byte[][] some = new byte[4][];
            for (int i = 0; i < 4; i++) {
                some[i] = (there >> i & 1) == 1 ? pieces[i] : new byte[0];
            }
            ByteBuffer plain = DenseTest.file(some);
            Assertions.assertEquals(plain, this.guesser.unpack(pack(plain), ByteBuffer.allocate(0)), "pieces " + there);
        }
    }

    @Test
    void whatWouldNotComeBackIsLeftAlone() throws IOException {
        // Edges that say something else than the neighbour, and what is no piece at all
        ByteBuffer apart = DenseTest.file(DenseTest.piece(this.random, 40, 0), DenseTest.piece(this.random, 40, 0), new byte[0], new byte[0]);
        Assertions.assertNull(this.guesser.pack(apart));
        Assertions.assertNull(this.guesser.pack(DenseTest.file(new byte[] {1, 0, 2, 0}, new byte[0], new byte[0], new byte[0])));
        Assertions.assertNull(this.guesser.pack(DenseTest.file(new byte[0], new byte[0], new byte[0], new byte[0])));
        byte[] cut = DenseTest.piece(this.random, 40, 0);
        Assertions.assertNull(this.guesser.pack(DenseTest.file(Arrays.copyOf(cut, cut.length - 1), new byte[0], new byte[0], new byte[0])));
        // And after all that it still works
        pack(land(this.random, 40, 8, 10));
    }

    @Test
    void aDamagedFileIsNoticed() throws IOException {
        byte[] file = pack(land(this.random, 40, 8, 10));
        for (int i = 0; i < 50; i++) {
            byte[] damaged = file.clone();
            damaged[this.random.nextInt(file.length)] ^= (byte) (1 << this.random.nextInt(8));
            Assertions.assertThrows(IOException.class, () -> this.guesser.unpack(damaged, ByteBuffer.allocate(0)));
            byte[] cut = Arrays.copyOf(file, this.random.nextInt(file.length));
            Assertions.assertThrows(IOException.class, () -> this.guesser.unpack(cut, ByteBuffer.allocate(0)));
        }
    }
}
