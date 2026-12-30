package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChunkLedgerTest {

    private static final int SAVED = 1000;
    private static final int FINGERPRINT = 77;

    @TempDir
    private Path folder;
    private Path file;

    @BeforeEach
    void writeOne() throws IOException {
        this.file = this.folder.resolve("chunks.gz");
        ChunkLedger ledger = new ChunkLedger(this.file);
        ledger.look(1, 1, SAVED, FINGERPRINT);
        ledger.look(2, 1, SAVED, FINGERPRINT);
        ledger.save(Set.of());
    }

    private ChunkLedger load() throws IOException {
        ChunkLedger ledger = new ChunkLedger(this.file);
        Assertions.assertTrue(ledger.load());
        return ledger;
    }

    @Test
    void knowsEveryChunkAgain() throws IOException {
        ChunkLedger ledger = load();
        Assertions.assertFalse(ledger.look(1, 1, SAVED + 1, FINGERPRINT));
        Assertions.assertTrue(ledger.look(1, 1, SAVED + 1, FINGERPRINT + 1));
        Assertions.assertTrue(ledger.look(3, 1, SAVED, FINGERPRINT), "never seen before");
    }

    /** Up to version 0.1.5. Whoever cannot read it draws the whole map again. */
    @Test
    void readsFilesFromBeforeTheyHadColumns() throws IOException {
        ByteBuffer now = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(this.file)));
        ByteBuffer older = ByteBuffer.allocate(now.capacity()).put(now.array());
        older.putInt(0, 2);
        // No patches, and one region: its place, and then the numbers of its chunks
        int start = 5 * Integer.BYTES;
        for (int i = 0; i < 1024; i++) {
            older.putInt(start + i * 2 * Integer.BYTES, now.getInt(start + i * Integer.BYTES));
            older.putInt(start + (i * 2 + 1) * Integer.BYTES, now.getInt(start + (1024 + i) * Integer.BYTES));
        }
        Pack.write(this.file, Pack.zip(older.array()));
        ChunkLedger ledger = load();
        Assertions.assertEquals(SAVED, ledger.savedAt(2, 1));
        Assertions.assertEquals(FINGERPRINT, ledger.fingerprint(2, 1));
        Assertions.assertEquals(0, ledger.savedAt(1, 2));
        ledger.save(Set.of());
        Assertions.assertArrayEquals(now.array(), Pack.unzip(Files.readAllBytes(this.file)));
    }

    @Test
    void knowsHowBlocksLooked() throws IOException {
        ChunkLedger ledger = load();
        Assertions.assertNull(ledger.looks(), "as in a map of version 0.1.5");
        DrawnLooks looks = new DrawnLooks(3, Long.MAX_VALUE - 5, 6);
        ledger.noteLooks(looks);
        ledger.save(Set.of());
        Assertions.assertEquals(looks, load().looks());
        Assertions.assertEquals(FINGERPRINT, load().fingerprint(2, 1));
    }

    @Test
    void aMapOfAnotherFormatHasToGo() throws IOException {
        ByteBuffer other = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(this.file)));
        Pack.write(this.file, Pack.zip(other.putInt(0, 1).array()));
        Assertions.assertFalse(new ChunkLedger(this.file).load());
    }

    @Test
    void anUpdateThatMakesOtherFingerprintsDrawsOnlyWhatWasSavedSince() throws IOException {
        byte[] older = Pack.unzip(Files.readAllBytes(this.file));
        Pack.write(this.file, Pack.zip(Arrays.copyOf(older, older.length - Integer.BYTES)));
        ChunkLedger ledger = load();
        int other = FINGERPRINT + 5;
        Assertions.assertFalse(ledger.look(1, 1, SAVED, other), "not saved since");
        Assertions.assertTrue(ledger.look(1, 1, SAVED, other + 1), "from here on it is known");
        Assertions.assertTrue(ledger.look(2, 1, SAVED + 1, other), "nobody knows, so it is drawn");
    }
}
