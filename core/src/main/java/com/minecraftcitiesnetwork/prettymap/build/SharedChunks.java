package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Saved chunks at the edge of a patch, kept for the patches next to it that are still to be drawn. A third of all chunks
 * would otherwise be read twice or more often, and unpacking them is most of the work of reading.
 */
final class SharedChunks {

    /** About 10 kB each. Enough for the edge of a map of 20 x 20 patches while it grows from its middle. */
    private static final int MOST = 4096;
    /** A chunk can be saved twice in one second. Only after that does the time say which of them it is. */
    private static final int SETTLED = 2;

    /** @param savedAt in seconds */
    record Shared(int savedAt, @NotNull List<ChunkSection> sections, int fingerprint) {
    }

    private final Map<ChunkPlace, Shared> chunks = new LinkedHashMap<>();

    /** Null when it is not here, or has been saved again. */
    @Nullable Shared at(@NotNull ChunkPlace chunk, int savedAt) {
        Shared shared = this.chunks.get(chunk);
        return shared == null || shared.savedAt != savedAt ? null : shared;
    }

    /** @param readAt when reading it began, in seconds */
    void add(@NotNull ChunkPlace chunk, @NotNull Shared shared, long readAt) {
        if (shared.savedAt + SETTLED > readAt) {
            return;
        }
        this.chunks.put(chunk, shared);
        if (this.chunks.size() > MOST) {
            this.chunks.remove(this.chunks.keySet().iterator().next());
        }
    }

    /** After a patch was drawn: keeps only those of its chunks that others need. */
    void tidy(@NotNull Collection<ChunkPlace> drawn, @NotNull Predicate<ChunkPlace> isNeeded) {
        for (ChunkPlace chunk : drawn) {
            if (this.chunks.containsKey(chunk) && !isNeeded.test(chunk)) {
                this.chunks.remove(chunk);
            }
        }
    }

    void clear() {
        this.chunks.clear();
    }
}
