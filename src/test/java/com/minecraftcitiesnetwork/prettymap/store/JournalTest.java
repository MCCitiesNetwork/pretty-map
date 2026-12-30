package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JournalTest {

    @TempDir
    private Path folder;

    /** On a full disk a part of a note may stay in the file. */
    @Test
    void aHalfNoteDoesNotSpoilThoseAfterIt() throws IOException {
        Path file = this.folder.resolve("list.log");
        Journal journal = new Journal(file, 3);
        journal.add(1, 2, 3);
        Files.write(file, new byte[] {9, 9, 9, 9, 9}, StandardOpenOption.APPEND);
        journal.add(4, 5, 6, 7, 8, 9);
        int[][] notes = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}};
        Assertions.assertArrayEquals(notes, new Journal(file, 3).read().toArray());
        Assertions.assertArrayEquals(notes, journal.read().toArray());
    }
}
