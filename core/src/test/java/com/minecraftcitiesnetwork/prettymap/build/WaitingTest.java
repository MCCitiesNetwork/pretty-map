package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WaitingTest {

    private static final long COST = 30;

    private final Waiting waiting = new Waiting();

    @Test
    void aSingleChangeIsDueAtOnce() {
        ChunkLedger.Place patch = new ChunkLedger.Place(1, 2);
        this.waiting.add(patch, new ChunkPlace(3, 4), 1000, 0);
        this.waiting.add(patch, new ChunkPlace(3, 5), 1100, 0);
        Assertions.assertEquals(1000, this.waiting.dueAt(patch));
        Assertions.assertEquals(Set.of(new ChunkPlace(3, 4), new ChunkPlace(3, 5)), this.waiting.take(patch));
        Assertions.assertNull(this.waiting.first());
    }

    @Test
    void whoBuildsAllTheTimeWaitsBetweenDrawings() {
        ChunkLedger.Place patch = new ChunkLedger.Place(0, 0);
        this.waiting.rest(patch, 1000, 200);
        this.waiting.add(patch, new ChunkPlace(0, 0), 1001, 0);
        Assertions.assertEquals(2600, this.waiting.dueAt(patch));
    }

    @Test
    void theOwnerMayWantALongerRest() {
        ChunkLedger.Place patch = new ChunkLedger.Place(0, 0);
        this.waiting.setRest(60_000, 0);
        this.waiting.rest(patch, 1000, 5000);
        this.waiting.add(patch, new ChunkPlace(0, 0), 1001, 0);
        Assertions.assertEquals(61_000, this.waiting.dueAt(patch));
        // And nobody waits for the end of it when it is a short one again
        this.waiting.setRest(400, 2000);
        Assertions.assertEquals(6000, this.waiting.dueAt(patch));
        Assertions.assertEquals(Set.of(new ChunkPlace(0, 0)), this.waiting.take(patch));
    }

    @Test
    void everyoneGetsATurnWhenManyBuildFarApart() {
        Map<ChunkLedger.Place, Integer> turns = new HashMap<>();
        long now = 0;
        for (int round = 0; round < 2000; round++) {
            for (int i = 0; i < 100; i++) {
                this.waiting.add(new ChunkLedger.Place(i, 0), new ChunkPlace(i * 16, 0), now, 0);
            }
            ChunkLedger.Place next = this.waiting.first();
            now = Math.max(now, this.waiting.dueAt(next)) + COST;
            this.waiting.take(next);
            this.waiting.rest(next, now, COST);
            turns.merge(next, 1, Integer::sum);
        }
        Assertions.assertEquals(100, turns.size());
        Assertions.assertTrue(turns.values().stream().allMatch(count -> count >= 19 && count <= 21), turns::toString);
    }
}
