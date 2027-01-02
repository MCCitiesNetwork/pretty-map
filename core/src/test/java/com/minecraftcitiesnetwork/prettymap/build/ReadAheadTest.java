package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadAheadTest {

    private static final ChunkPlace CHUNK = new ChunkPlace(0, 0);

    @TempDir
    private Path folder;
    private final ReadThreads threads = new ReadThreads();

    @AfterEach
    void close() {
        this.threads.close();
    }

    private static @NotNull String firstKind(@NotNull ReadAhead ahead) throws IOException {
        ReadAhead.Saved saved = ahead.take(CHUNK);
        Assertions.assertNotNull(saved);
        Assertions.assertNotNull(saved.sections());
        return saved.sections().getFirst().kinds()[0];
    }

    @Test
    void whatWasSavedAgainIsReadAgain() throws IOException {
        ReadAhead ahead = new ReadAhead(this.folder, this.threads, new WholeRegions());
        TestWorld.write(this.folder, 7, "stone", "stone");
        ahead.need(List.of(CHUNK));
        Assertions.assertEquals("stone[a=1,b=2]", firstKind(ahead));
        TestWorld.write(this.folder, 8, "gold", "stone");
        ahead.need(List.of(CHUNK));
        Assertions.assertEquals("gold[a=1,b=2]", firstKind(ahead));
    }

    @Test
    void theThreadThatDrawsNeedNotWorkOutFingerprints() throws IOException {
        TestWorld.write(this.folder, 7, "stone", "stone");
        ReadAhead ahead = new ReadAhead(this.folder, this.threads, new WholeRegions());
        ahead.need(List.of(CHUNK));
        ReadAhead.Saved saved = ahead.take(CHUNK);
        Assertions.assertNotNull(saved);
        Assertions.assertEquals(7, saved.savedAt());
        Assertions.assertEquals(ChunkReader.fingerprint(saved.sections()), saved.fingerprint());
        Assertions.assertNotEquals(ChunkReader.fingerprint(null), saved.fingerprint());
    }

    @Test
    void aChunkThatCouldNotBeReadIsTriedAgain() throws IOException {
        TestWorld.write(this.folder, 7, "stone", "stone");
        Path file = this.folder.resolve("r.0.0.mca");
        byte @NotNull [] good = Files.readAllBytes(file);
        byte[] bad = good.clone();
        Arrays.fill(bad, 2 * 4096 + 8, 2 * 4096 + 40, (byte) 99);
        Files.write(file, bad);
        ReadAhead ahead = new ReadAhead(this.folder, this.threads, new WholeRegions());
        ahead.need(List.of(CHUNK));
        Assertions.assertThrows(IOException.class, () -> ahead.take(CHUNK));
        Files.write(file, good);
        ahead.need(List.of(CHUNK));
        Assertions.assertEquals("stone[a=1,b=2]", firstKind(ahead));
    }

    @Test
    void whatNobodyNeedsOrSavedIsNotThere() throws IOException {
        TestWorld.write(this.folder, 7, "stone", "stone");
        ReadAhead ahead = new ReadAhead(this.folder, this.threads, new WholeRegions());
        ahead.need(List.of(CHUNK, new ChunkPlace(40, 0)));
        Assertions.assertNull(ahead.take(new ChunkPlace(40, 0)));
        ahead.need(List.of(new ChunkPlace(1, 1)));
        Assertions.assertNull(ahead.take(CHUNK));
    }
}
