package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FreshSavesTest {

    private static final ChunkPlace HERE = new ChunkPlace(3, 4);
    private static final ChunkPlace THERE = new ChunkPlace(-3, 4);
    private static final int START = 1_000_000;

    @TempDir
    private Path folder;
    private FreshSaves saves;

    @BeforeEach
    void start() throws IOException {
        save(HERE, START - 100, START * 1000L);
        save(THERE, START - 100, START * 1000L);
        this.saves = new FreshSaves(new RegionFolder(this.folder));
        Assertions.assertFalse(isFresh(HERE, START * 1000L + 200));
    }

    private void save(@NotNull ChunkPlace chunk, int second, long fileTouched) throws IOException {
        TestWorld.write(this.folder, second, List.of(chunk), place -> List.of());
        Files.setLastModifiedTime(new RegionFolder(this.folder).file(chunk.x() >> 5, chunk.z() >> 5),
                FileTime.fromMillis(fileTouched));
    }

    private boolean isFresh(@NotNull ChunkPlace chunk, long now) {
        this.saves.startRound(now);
        return this.saves.isFresh(chunk);
    }

    @Test
    void aSaveIsSeenInTheNextRound() throws IOException {
        long now = START * 1000L + 60_000;
        Assertions.assertFalse(isFresh(HERE, now));
        save(HERE, START + 60, now + 100);
        Assertions.assertTrue(isFresh(HERE, now + 200));
        Assertions.assertFalse(this.saves.isFresh(THERE));
        Assertions.assertFalse(this.saves.isFresh(new ChunkPlace(5, 5)), "another chunk of the same region");
        // It may be named again for a moment, until the time of the file is sure to tell
        isFresh(HERE, now + 2_500);
        Assertions.assertFalse(isFresh(HERE, now + 2_700), "nothing was saved since");
    }

    @Test
    void aSecondSaveInTheSameSecondIsSeenAsWell() throws IOException {
        long now = START * 1000L + 60_000;
        save(HERE, START + 60, now + 100);
        Assertions.assertTrue(isFresh(HERE, now + 200));
        save(HERE, START + 60, now + 300);
        Assertions.assertTrue(isFresh(HERE, now + 400));
    }

    /** Some disks note the time of a change only roughly, so two changes may bear the same. */
    @Test
    void aSaveThatDoesNotChangeTheTimeOfTheFileIsSeenAsWell() throws IOException {
        long now = START * 1000L + 60_000;
        save(HERE, START + 59, now);
        Assertions.assertTrue(isFresh(HERE, now + 200));
        save(HERE, START + 60, now);
        Assertions.assertTrue(isFresh(HERE, now + 400));
    }

    @Test
    void aNewRegionIsSeen() throws IOException {
        ChunkPlace far = new ChunkPlace(100, 100);
        long now = START * 1000L + 60_000;
        Assertions.assertFalse(isFresh(far, now));
        save(far, START + 60, now + 100);
        Assertions.assertTrue(isFresh(far, now + 200));
    }
}
