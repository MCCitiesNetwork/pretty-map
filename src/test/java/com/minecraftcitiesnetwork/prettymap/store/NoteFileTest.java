package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NoteFileTest {

    private static final ChunkPlace HERE = new ChunkPlace(-3, 7);
    private static final ChunkPlace THERE = new ChunkPlace(0, 0);

    @TempDir
    private Path folder;
    private Path file;

    @BeforeEach
    void name() {
        this.file = this.folder.resolve("light/saved.log");
    }

    private static @NotNull Map<ChunkPlace, String> all(@NotNull NoteFile notes) {
        Map<ChunkPlace, String> all = new HashMap<>();
        notes.places().forEach(place -> all.put(place, new String(notes.note(place))));
        return all;
    }

    @Test
    void theLatestNoteOfEachPlaceCounts() throws IOException {
        NoteFile notes = new NoteFile(this.file);
        Assertions.assertFalse(notes.isThere());
        notes.put(HERE, "one".getBytes());
        notes.put(THERE, "two".getBytes());
        notes.put(HERE, "three".getBytes());
        Assertions.assertEquals(Map.of(HERE, "three", THERE, "two"), all(notes));
        Assertions.assertEquals(all(notes), all(new NoteFile(this.file)));
        notes.remove(HERE);
        Assertions.assertEquals(Map.of(THERE, "two"), all(new NoteFile(this.file)));
        notes.clear();
        Assertions.assertTrue(new NoteFile(this.file).isThere());
        Assertions.assertEquals(Map.of(), all(new NoteFile(this.file)));
    }

    @Test
    void nothingOfOldNotesIsLeftInAShortenedFile() throws IOException {
        NoteFile notes = new NoteFile(this.file);
        Assertions.assertFalse(notes.shorten());
        Assertions.assertFalse(notes.isThere());
        notes.put(HERE, "one".getBytes());
        Assertions.assertFalse(notes.shorten());
        notes.put(HERE, "three".getBytes());
        Assertions.assertTrue(Files.readString(this.file, StandardCharsets.ISO_8859_1).contains("one"));
        Assertions.assertTrue(notes.shorten());
        Assertions.assertFalse(Files.readString(this.file, StandardCharsets.ISO_8859_1).contains("one"));
        Assertions.assertEquals(Map.of(HERE, "three"), all(new NoteFile(this.file)));
        notes.put(THERE, "two".getBytes());
        Assertions.assertEquals(Map.of(HERE, "three", THERE, "two"), all(new NoteFile(this.file)));
    }

    /** Wherever a kill or a power cut ends the file, all that came before is there, and what comes afterwards is found as well. */
    @Test
    void whateverIsCutOffOnlyTheLastNotesAreLost() throws IOException {
        NoteFile notes = new NoteFile(this.file);
        List<Map<ChunkPlace, String>> states = new ArrayList<>(List.of(Map.of()));
        List<Long> sizes = new ArrayList<>(List.of(0L));
        for (int i = 0; i < 6; i++) {
            if (i == 4) {
                notes.remove(HERE);
            } else {
                notes.put(i % 2 == 0 ? HERE : THERE, ("note " + i).getBytes());
            }
            states.add(all(notes));
            sizes.add(Files.size(this.file));
        }
        byte[] whole = Files.readAllBytes(this.file);
        for (int length = 0; length <= whole.length; length++) {
            for (boolean isFull : new boolean[] {false, true}) {
                // Some disks have the length already, but not what was written
                byte[] cut = new byte[isFull ? whole.length : length];
                System.arraycopy(whole, 0, cut, 0, length);
                Files.write(this.file, cut);
                int state = 0;
                while (state + 1 < sizes.size() && sizes.get(state + 1) <= length) {
                    state++;
                }
                NoteFile again = new NoteFile(this.file);
                Assertions.assertEquals(states.get(state), all(again));
                again.put(new ChunkPlace(9, 9), "after".getBytes());
                Map<ChunkPlace, String> expected = new HashMap<>(states.get(state));
                expected.put(new ChunkPlace(9, 9), "after");
                Assertions.assertEquals(expected, all(new NoteFile(this.file)));
            }
        }
    }

    @Test
    void theFileStaysSmallHoweverOftenThingsChange() throws IOException {
        Random random = new Random(5);
        NoteFile notes = new NoteFile(this.file);
        Map<ChunkPlace, String> expected = new HashMap<>();
        long written = 0;
        long added = 0;
        long size = 0;
        for (int i = 0; i < 3000; i++) {
            ChunkPlace place = new ChunkPlace(random.nextInt(8), random.nextInt(8));
            String note = "x".repeat(100 + random.nextInt(300)) + i;
            notes.put(place, note.getBytes());
            expected.put(place, note);
            long now = Files.size(this.file);
            added += 16 + note.length();
            written += now == size + 16 + note.length() ? 16 + note.length() : now;
            size = now;
            long needed = expected.values().stream().mapToLong(each -> 16 + each.length()).sum();
            Assertions.assertTrue(size <= Math.max(4096, needed * 3 / 2), size + " for " + needed);
        }
        Assertions.assertEquals(expected, all(new NoteFile(this.file)));
        Assertions.assertTrue(written < added * 3.5, written + " for " + added);
    }

    @Test
    void whatCouldNotBeWrittenIsWrittenWithTheNextNote() throws IOException {
        NoteFile notes = new NoteFile(this.file);
        Files.createDirectories(this.file.resolve("in the way"));
        Assertions.assertThrows(IOException.class, () -> notes.put(HERE, "one".getBytes()));
        Files.delete(this.file.resolve("in the way"));
        Files.delete(this.file);
        // Half of it may have come to the disk
        Files.write(this.file, new byte[20], StandardOpenOption.CREATE);
        notes.put(THERE, "two".getBytes());
        Assertions.assertEquals(Map.of(HERE, "one", THERE, "two"), all(new NoteFile(this.file)));
    }
}
