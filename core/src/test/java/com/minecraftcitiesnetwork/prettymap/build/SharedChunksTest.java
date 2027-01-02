package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SharedChunksTest {

    private static final ChunkPlace HERE = new ChunkPlace(3, 4);
    private static final ChunkPlace THERE = new ChunkPlace(5, 4);

    private final SharedChunks chunks = new SharedChunks();

    @Test
    void aChunkThatWasSavedAgainIsReadAgain() {
        this.chunks.add(HERE, new SharedChunks.Shared(100, List.of(), 7), 200);
        Assertions.assertEquals(7, this.chunks.at(HERE, 100).fingerprint());
        Assertions.assertNull(this.chunks.at(HERE, 101));
    }

    @Test
    void aChunkThatMayBeSavedAgainInTheSameSecondIsNotKept() {
        this.chunks.add(HERE, new SharedChunks.Shared(100, List.of(), 7), 101);
        Assertions.assertNull(this.chunks.at(HERE, 100));
    }

    @Test
    void onlyWhatOtherPatchesNeedStays() {
        this.chunks.add(HERE, new SharedChunks.Shared(100, List.of(), 7), 200);
        this.chunks.add(THERE, new SharedChunks.Shared(100, List.of(), 8), 200);
        this.chunks.tidy(List.of(HERE, THERE), THERE::equals);
        Assertions.assertNull(this.chunks.at(HERE, 100));
        Assertions.assertNotNull(this.chunks.at(THERE, 100));
    }
}
