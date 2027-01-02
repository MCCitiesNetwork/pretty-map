package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Tells which chunks the server has just saved, within a moment and for next to nothing: only when a region file was
 * touched is its index read, and never a chunk. May name a chunk more than once. For one thread.
 */
public final class FreshSaves {

    private static final int SECOND = 1000;
    /** Some disks note only whole seconds, so for this long the time of a file may hide one more change. */
    private static final long ROUGHLY = 2 * SECOND;

    private static final class Region {

        /** When it was last looked at in full, in milliseconds. */
        private long lookedAt;
        private long touched = -1;
        private long round;
        /** When its chunks were saved, in seconds. Null when it was not touched since the round before. */
        private int[] savedAt;
        /** Whatever was saved in this second or later may be new. */
        private long since;
    }

    private final RegionFolder folder;
    private final Map<ChunkPlace, Region> regions = new HashMap<>();
    private long now;
    private long round;

    public FreshSaves(@NotNull RegionFolder folder) {
        this.folder = folder;
    }

    /** In one round, each region file is looked at once at most. */
    public void startRound(long now) {
        this.now = now;
        this.round++;
    }

    /** Whether the chunk was saved since the round before, or a little earlier. */
    public boolean isFresh(@NotNull ChunkPlace chunk) {
        ChunkPlace place = new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5);
        Region region = this.regions.computeIfAbsent(place, key -> new Region());
        if (region.round != this.round) {
            look(place, region);
        }
        return region.savedAt != null && region.savedAt[(chunk.x() & 31) + (chunk.z() & 31) * 32] >= region.since;
    }

    private void look(@NotNull ChunkPlace place, @NotNull Region region) {
        region.round = this.round;
        region.savedAt = null;
        // 0 when there is no such file
        long touched = this.folder.file(place.x(), place.z()).toFile().lastModified();
        long before = region.lookedAt == 0 ? this.now : region.lookedAt;
        if (touched != region.touched) {
            try {
                region.savedAt = this.folder.savedAt(place.x(), place.z());
            } catch (IOException ex) {
                // Most likely it is just being written. The next round looks again, as far back as this one
                region.lookedAt = before;
                return;
            }
            // The server takes the time a moment before it writes
            region.since = before / SECOND - 1;
            region.touched = this.now - touched < ROUGHLY ? -1 : touched;
        }
        region.lookedAt = this.now;
    }
}
