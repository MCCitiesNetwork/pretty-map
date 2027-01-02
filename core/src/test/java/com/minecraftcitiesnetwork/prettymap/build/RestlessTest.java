package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RestlessTest {

    private static final ChunkPlace CHUNK = new ChunkPlace(5, 6);

    private final Restless restless = new Restless();

    @Test
    void buildingNeverWaits() {
        for (int i = 1; i < 200; i++) {
            Assertions.assertEquals(0, this.restless.delay(CHUNK, i, 100_000 + i * 300));
        }
    }

    @Test
    void aClockWaitsButABlockThatIsTakenBackDoesNot() {
        long now = 100_000;
        for (int i = 0; i < 4; i++) {
            Assertions.assertEquals(0, this.restless.delay(CHUNK, 1 + i % 2, now += 300));
        }
        for (int i = 0; i < 6; i++) {
            this.restless.delay(CHUNK, 1 + i % 2, now += 300);
        }
        Assertions.assertTrue(this.restless.delay(CHUNK, 1, now + 300) > 0);
        Assertions.assertEquals(0, this.restless.delay(CHUNK, 77, now + 600));
    }
}
