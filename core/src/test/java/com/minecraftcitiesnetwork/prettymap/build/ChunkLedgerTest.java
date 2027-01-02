package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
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

    /** Changes many chunks in turns, once with all in memory and once with nearly nothing. */
    @Test
    void withLittleInMemoryItSaysTheSame() throws IOException {
        Path other = this.folder.resolve("other.gz");
        ChunkLedger few = new ChunkLedger(this.file, 1);
        Assertions.assertTrue(few.load());
        ChunkLedger all = new ChunkLedger(other, Integer.MAX_VALUE);
        all.look(1, 1, SAVED, FINGERPRINT);
        all.look(2, 1, SAVED, FINGERPRINT);
        Random random = new Random(5);
        for (int i = 0; i < 4000; i++) {
            int x = random.nextInt(-200, 200);
            int z = random.nextInt(-200, 200);
            Assertions.assertEquals(all.savedAt(x, z), few.savedAt(x, z));
            Assertions.assertEquals(all.fingerprint(x, z), few.fingerprint(x, z));
            if (i % 3 == 0) {
                int fingerprint = random.nextInt(3);
                Assertions.assertEquals(all.look(x, z, i + 1, fingerprint), few.look(x, z, i + 1, fingerprint));
            }
            if (i % 500 == 499) {
                few.save(Set.of());
                Assertions.assertTrue(few.groupsHere() <= 1, "what is saved need not stay in memory");
                all.save(Set.of());
            }
            if (i % 1500 == 1499) {
                few = new ChunkLedger(this.file, 1);
                Assertions.assertTrue(few.load());
            }
        }
        few.save(Set.of());
        ChunkLedger again = load();
        for (int x = -200; x < 200; x++) {
            for (int z = -200; z < 200; z++) {
                Assertions.assertEquals(all.savedAt(x, z), again.savedAt(x, z));
                Assertions.assertEquals(all.fingerprint(x, z), again.fingerprint(x, z));
            }
        }
    }

    @Test
    void whatIsNotSavedYetIsNotInTheFile() throws IOException {
        ChunkLedger ledger = new ChunkLedger(this.file, 1);
        Assertions.assertTrue(ledger.load());
        for (int i = 0; i < 5; i++) {
            ledger.look(i * 64, 0, SAVED + 1, FINGERPRINT);
        }
        Assertions.assertEquals(5, ledger.groupsHere());
        Assertions.assertEquals(0, load().savedAt(64, 0), "after a kill the patches there count as they did before");
        Assertions.assertEquals(SAVED + 1, ledger.savedAt(64, 0));
    }

    /** As the plugin wrote it before the file had parts. */
    @Test
    void allInOnePartSaysTheSame() throws IOException {
        ChunkLedger ledger = load();
        ledger.look(500, 500, SAVED, FINGERPRINT);
        ledger.save(Set.of());
        ByteBuffer all = ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(this.file)));
        Assertions.assertEquals(3, all.getInt(0));
        Assertions.assertEquals(2, all.getInt(2 * Integer.BYTES), "regions");
        Pack.write(this.file, Pack.zip(all.array()));
        ChunkLedger asOne = load();
        Assertions.assertTrue(asOne.isOld());
        Assertions.assertEquals(FINGERPRINT, asOne.fingerprint(500, 500));
        asOne.save(Set.of());
        Assertions.assertFalse(asOne.isOld());
        Assertions.assertFalse(load().isOld());
        Assertions.assertEquals(all, ByteBuffer.wrap(Pack.unzip(Files.readAllBytes(this.file))));
    }

    @Test
    void aFileThatBreaksLaterCountsAsNeverLookedAt() throws IOException {
        ChunkLedger ledger = new ChunkLedger(this.file, 1);
        Assertions.assertTrue(ledger.load());
        byte[] broken = Files.readAllBytes(this.file);
        // In the middle of the chunks
        Arrays.fill(broken, broken.length / 2, broken.length / 2 + 8, (byte) 0x55);
        Files.write(this.file, broken);
        Assertions.assertEquals(0, ledger.savedAt(1, 1));
        Assertions.assertTrue(ledger.look(1, 1, SAVED, FINGERPRINT), "so it is drawn again");
        ledger.save(Set.of());
        Assertions.assertEquals(SAVED, load().savedAt(1, 1));
        Assertions.assertEquals(0, load().savedAt(2, 1));
    }

    @Test
    void aFileThatIsGoneIsWrittenAnew() throws IOException {
        ChunkLedger ledger = new ChunkLedger(this.file, 1);
        Assertions.assertTrue(ledger.load());
        ledger.look(500, 500, SAVED, FINGERPRINT);
        Files.delete(this.file);
        ledger.save(Set.of());
        Assertions.assertEquals(SAVED, load().savedAt(500, 500));
        Assertions.assertEquals(0, load().savedAt(1, 1));
    }
}
