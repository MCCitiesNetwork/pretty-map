package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LightFilesTest {

    private static final int CELLS = 256 * 256;

    @TempDir
    private Path map;

    private @NotNull Map<String, Long> list() throws IOException {
        MapFile list = LightFiles.read(this.map, "list.gz", -1);
        Assertions.assertNotNull(list);
        Assertions.assertFalse(list.isFixed());
        ByteBuffer in = ByteBuffer.wrap(Pack.unzip(list.packed())).order(ByteOrder.LITTLE_ENDIAN);
        Map<String, Long> all = new HashMap<>();
        while (in.hasRemaining()) {
            all.put(in.getInt() + "/" + in.getInt() + "_" + in.getInt() + ".gz", in.getInt() & 0xffffffffL);
        }
        return all;
    }

    @Test
    void lightComesBackAsItWas() throws IOException {
        Random random = new Random(3);
        char[] cells = new char[CELLS];
        for (int i = 0; i < CELLS; i++) {
            cells[i] = random.nextInt(4) > 0 ? 0 : (char) (random.nextInt(256) << 4 | 1 + random.nextInt(15));
        }
        LightFiles files = new LightFiles(this.map);
        files.put(-3, 7, cells);
        files.saveList();
        Assertions.assertArrayEquals(cells, new LightFiles(this.map).cells(-3, 7));
        Assertions.assertArrayEquals(new char[CELLS], files.cells(0, 0));
    }

    @Test
    void lightUnderCoverComesBackAsItWas() throws IOException {
        byte[][][] chunks = new byte[LightFiles.CHUNKS][][];
        chunks[5] = new byte[12][];
        chunks[1023] = new byte[12][];
        chunks[5][0] = new byte[256];
        chunks[5][0][0] = 7;
        chunks[5][11] = new byte[256];
        chunks[5][11][255] = (byte) (15 << 4);
        chunks[1023][1] = new byte[256];
        chunks[1023][1][94] = 1;
        LightFiles files = new LightFiles(this.map);
        files.putBricks(-3, 7, chunks);
        files.saveList();
        Assertions.assertEquals(Set.of("3/-3_7.gz"), list().keySet());
        Assertions.assertArrayEquals(chunks, new LightFiles(this.map).bricks(-3, 7));
        // Dark again
        files.putBricks(-3, 7, new byte[LightFiles.CHUNKS][][]);
        files.saveList();
        Assertions.assertEquals(Set.of(), list().keySet());
        Assertions.assertArrayEquals(new byte[LightFiles.CHUNKS][][], files.bricks(-3, 7));
    }

    @Test
    void aFileThatIsNewerThanTheListDoesNotCountAsTheOldOne() throws IOException {
        char[] before = new char[CELLS];
        before[9] = 70 << 4 | 15;
        LightFiles files = new LightFiles(this.map);
        files.put(-3, 7, before);
        files.saveList();
        char[] after = new char[CELLS];
        after[9] = 70 << 4 | 3;
        files.put(-3, 7, after);
        // Killed before the list was saved
        LightFiles again = new LightFiles(this.map);
        again.put(-3, 7, before);
        again.saveList();
        Assertions.assertArrayEquals(before, new LightFiles(this.map).cells(-3, 7));
    }

    /** A lamp in land that was dark before, a kill before the list was saved, and the lamp is gone again. */
    @Test
    void aFileThatIsNotInTheListGoesOnceItIsDark() throws IOException {
        char[] lit = new char[CELLS];
        Arrays.fill(lit, (char) (70 << 4 | 15));
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, lit);
        files.saveList();
        char[] before = new LightFiles(this.map).cells(0, 0);
        files.put(1, 0, lit);
        LightFiles again = new LightFiles(this.map);
        again.put(1, 0, new char[CELLS]);
        again.saveList();
        Assertions.assertArrayEquals(before, new LightFiles(this.map).cells(0, 0));
        Assertions.assertFalse(Files.exists(this.map.resolve("light/0/1_0.gz")), "the file");
        LightFiles wanted = new LightFiles(this.map.resolve("wanted"));
        wanted.put(0, 0, lit);
        Assertions.assertArrayEquals(Files.readAllBytes(this.map.resolve("wanted/light/1/0_0.gz")), Files.readAllBytes(this.map.resolve("light/1/0_0.gz")), "from farther away");
    }

    @Test
    void fromFartherAwayTheSamePlaceShines() throws IOException {
        char[] cells = new char[CELLS];
        cells[4 * 256 + 9] = 70 << 4 | 15;
        LightFiles files = new LightFiles(this.map);
        files.put(-3, 7, cells);
        files.saveList();
        Assertions.assertEquals(Set.of("0/-3_7.gz", "1/-1_1.gz", "2/-1_0.gz"), list().keySet());
        // The second of four files from the west, and the last from the north
        char[] coarse = coarse("1/-1_1.gz");
        Assertions.assertEquals(70 << 4 | 4, coarse[(3 * 64 + 1) * 256 + 64 + 2]);
    }

    private char @NotNull [] coarse(@NotNull String name) throws IOException {
        // The same file under the name of a fine one, as only those can be asked for
        LightFiles other = new LightFiles(this.map.resolve("other"));
        other.put(0, 0, one());
        Files.copy(this.map.resolve("light").resolve(name), this.map.resolve("other/light/0/0_0.gz"),
                StandardCopyOption.REPLACE_EXISTING);
        return other.cells(0, 0);
    }

    private static char @NotNull [] one() {
        char[] cells = new char[CELLS];
        cells[0] = 0x11;
        return cells;
    }

    @Test
    void aVersionStandsForItsContent() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        files.saveList();
        long version = list().get("0/0_0.gz");
        MapFile file = LightFiles.read(this.map, "0/0_0.gz", version);
        Assertions.assertNotNull(file);
        Assertions.assertTrue(file.isFixed());
        Assertions.assertFalse(LightFiles.read(this.map, "0/0_0.gz", version + 1).isFixed());
    }

    @Test
    void whereLampsGoOutTheFilesGoToo() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        files.put(0, 0, new char[CELLS]);
        files.saveList();
        Assertions.assertTrue(list().isEmpty());
        Assertions.assertNull(LightFiles.read(this.map, "0/0_0.gz", -1));
        Assertions.assertNull(LightFiles.read(this.map, "2/0_0.gz", -1));
    }

    @Test
    void beforeAnythingIsFoundTheListIsEmpty() throws IOException {
        Assertions.assertTrue(list().isEmpty());
    }

    @Test
    void whatCouldNotBeWrittenIsWrittenTheNextTime() throws IOException {
        LightFiles files = new LightFiles(this.map);
        Path inTheWay = this.map.resolve("light/1/0_0.gz/x");
        Files.createDirectories(inTheWay);
        Assertions.assertThrows(IOException.class, () -> files.put(0, 0, one()));
        Files.delete(inTheWay);
        Files.delete(inTheWay.getParent());
        files.put(0, 0, one());
        files.saveList();
        Assertions.assertEquals(Set.of("0/0_0.gz", "1/0_0.gz", "2/0_0.gz"), list().keySet());
    }

    @Test
    void aDamagedListIsMadeAnew() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        files.saveNotes(Map.of(new ChunkPlace(0, 0), new int[] {1, 2}));
        files.saveList();
        Files.write(this.map.resolve("light/list.gz"), new byte[0]);
        LightFiles again = new LightFiles(this.map);
        Assertions.assertNull(again.note(0, 0), "so that every region is read again");
        again.saveList();
        Assertions.assertTrue(list().isEmpty());
    }

    /** Up to version 0.1.5. Without them all chunks of the world would be read again. */
    @Test
    void notesOfOlderVersionsAreTakenOver() throws IOException {
        Path older = this.map.resolve("light/saved");
        int[] note = new int[1025];
        note[7] = 1_700_000_000;
        ByteBuffer bytes = ByteBuffer.allocate(note.length * Integer.BYTES);
        bytes.asIntBuffer().put(note);
        Files.createDirectories(older);
        Files.write(older.resolve("-1_2.gz"), Pack.zip(bytes.array()));
        Files.write(older.resolve("0_3.gz"), Pack.zip(bytes.array()));
        LightFiles files = new LightFiles(this.map);
        Assertions.assertArrayEquals(note, files.note(-1, 2));
        Assertions.assertTrue(Files.notExists(older));
        files.remove(-1, 2);
        // As after a kill before all of them were deleted
        Files.createDirectories(older);
        Files.write(older.resolve("-1_2.gz"), Pack.zip(bytes.array()));
        LightFiles again = new LightFiles(this.map);
        Assertions.assertNull(again.note(-1, 2));
        Assertions.assertArrayEquals(note, again.note(0, 3));
        Assertions.assertTrue(Files.notExists(older));
    }

    @Test
    void filesArePackedSmallerAndKeepTheirVersion() throws IOException {
        Random random = new Random(3);
        char[] cells = new char[CELLS];
        for (int i = 0; i < CELLS; i++) {
            cells[i] = random.nextInt(4) > 0 ? 0 : (char) (random.nextInt(9) << 4 | 1 + random.nextInt(15));
        }
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, cells);
        files.saveList();
        Map<String, Long> before = list();
        Assertions.assertFalse(files.tidy(System.currentTimeMillis()), "too soon");
        LightFiles again = new LightFiles(this.map);
        long was = Files.size(this.map.resolve("light/0/0_0.gz"));
        while (again.tidy(System.currentTimeMillis())) {
            // A few milliseconds each time
        }
        Assertions.assertTrue(Files.size(this.map.resolve("light/0/0_0.gz")) < was);
        again.saveList();
        Assertions.assertEquals(before, list());
        Assertions.assertArrayEquals(cells, again.cells(0, 0));
        Assertions.assertTrue(LightFiles.read(this.map, "0/0_0.gz", before.get("0/0_0.gz")).isFixed());
    }

    @Test
    void whatFitsIntoOneBlockStaysAsItIs() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        Path file = this.map.resolve("light/0/0_0.gz");
        byte[] was = Files.readAllBytes(file);
        while (files.tidy(Long.MAX_VALUE)) {
            // Until all of them are done
        }
        Assertions.assertArrayEquals(was, Files.readAllBytes(file));
    }

    @Test
    void whatIsSeenFromAfarStaysQuickToUnpack() throws IOException {
        Random random = new Random(3);
        LightFiles files = new LightFiles(this.map);
        for (int x = 0; x < 4; x++) {
            char[] cells = new char[CELLS];
            for (int i = 0; i < CELLS; i++) {
                cells[i] = (char) (random.nextInt(9) << 4 | 1 + random.nextInt(15));
            }
            files.put(x, 0, cells);
        }
        Path file = this.map.resolve("light/1/0_0.gz");
        byte[] was = Files.readAllBytes(file);
        Assertions.assertTrue(was.length > NoteFile.BLOCK);
        while (files.tidy(Long.MAX_VALUE)) {
            // Until all of them are done
        }
        Assertions.assertArrayEquals(was, Files.readAllBytes(file));
    }

    @Test
    void lampsThatChangeWhileTheirFileIsPackedShow() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        Assertions.assertTrue(files.tidy(Long.MAX_VALUE));
        files.put(0, 0, new char[CELLS]);
        while (files.tidy(Long.MAX_VALUE)) {
            // Until all of them are done
        }
        for (int level = 0; level < 3; level++) {
            Assertions.assertTrue(Files.notExists(this.map.resolve("light/" + level + "/0_0.gz")), "level " + level);
        }
    }

    @Test
    void aDamagedRoughFileIsPutTogetherAgain() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        files.put(1, 0, one());
        Files.write(this.map.resolve("light/1/0_0.gz"), new byte[0]);
        char[] cells = one();
        cells[0] = 0x12;
        files.put(1, 0, cells);
        Files.copy(this.map.resolve("light/1/0_0.gz"), this.map.resolve("light/0/0_0.gz"), StandardCopyOption.REPLACE_EXISTING);
        char[] rough = files.cells(0, 0);
        Assertions.assertTrue(rough[0] != 0 && rough[64] != 0);
    }

    @Test
    void theSameListIsNotWrittenAgain() throws IOException {
        LightFiles files = new LightFiles(this.map);
        files.put(0, 0, one());
        files.saveList();
        Files.delete(this.map.resolve("light/list.gz"));
        files.put(0, 0, one());
        files.saveList();
        Assertions.assertTrue(Files.notExists(this.map.resolve("light/list.gz")));
    }
}
