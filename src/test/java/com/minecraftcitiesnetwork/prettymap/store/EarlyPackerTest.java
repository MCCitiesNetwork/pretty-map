package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyPackerTest {

    private static final PieceStore.Key WHOLE = new PieceStore.Key(0, -1, 2);
    private static final PieceStore.Key PART = new PieceStore.Key(2, 0, 0);
    private static final PieceStore.Key EMPTY = new PieceStore.Key(1, 0, 0);

    private final EarlyPacker packer = new EarlyPacker();
    @TempDir
    private Path early;
    @TempDir
    private Path late;

    /** One whole file in which a piece is empty, one of which three pieces belong to others, and one with nothing in it. */
    private static @NotNull List<Piece> pieces(int seed) {
        Random random = new Random(seed);
        List<Piece> pieces = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            byte[] content = new byte[100 + random.nextInt(3000)];
            random.nextBytes(content);
            pieces.add(new Piece(0, -2 + (i & 1), 4 + (i >> 1), i == 2 ? null : ByteBuffer.wrap(content)));
            pieces.add(new Piece(1, i & 1, i >> 1, null));
        }
        pieces.add(new Piece(2, 1, 0, ByteBuffer.wrap(new byte[] {(byte) seed, 2, 3, 4})));
        return pieces;
    }

    private static byte @NotNull [] file(@NotNull Path folder, @NotNull PieceStore.Key key) throws IOException {
        return Files.readAllBytes(folder.resolve(key.level() + "/" + key.x() + "_" + key.z() + ".gz"));
    }

    @Test
    void onlyWholeFilesArePackedEarly() {
        Assertions.assertEquals(Set.of(WHOLE, EMPTY), this.packer.pack(pieces(1)).keySet());
    }

    /** Also when there are files from before, and when nothing is different. */
    @Test
    void theStoreWritesTheSameFiles() throws IOException {
        PieceStore one = new PieceStore(this.early);
        PieceStore other = new PieceStore(this.late);
        for (int seed : new int[] {1, 2, 2, 3}) {
            Map<PieceStore.Key, byte[]> packed = this.packer.pack(pieces(seed));
            Assertions.assertEquals(other.put(pieces(seed)), one.put(pieces(seed), packed));
            for (PieceStore.Key key : List.of(WHOLE, PART)) {
                Assertions.assertArrayEquals(file(this.late, key), file(this.early, key));
            }
            Assertions.assertEquals(0, one.stateOf(EMPTY).pieces());
        }
        int before = one.stateOf(WHOLE).version();
        Assertions.assertTrue(one.put(pieces(3), this.packer.pack(pieces(3))).isEmpty());
        Assertions.assertEquals(before, one.stateOf(WHOLE).version());
    }

    /** The store has to use what was packed, or the thread that writes does all of it again. */
    @Test
    void whatIsPackedIsNotPackedAgain() throws IOException {
        PieceStore store = new PieceStore(this.early);
        byte[] packed = this.packer.pack(pieces(1)).get(WHOLE);
        Packer.note(packed, Packer.SMALL);
        store.put(pieces(1), Map.of(WHOLE, packed));
        Assertions.assertArrayEquals(packed, file(this.early, WHOLE));
    }
}
