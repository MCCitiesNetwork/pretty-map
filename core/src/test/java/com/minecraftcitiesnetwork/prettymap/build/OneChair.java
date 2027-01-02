package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** A single thing that stands in the middle of a chunk, and always has. */
public record OneChair(@NotNull ChunkPlace chunk) implements Props {

    @Override
    public boolean isReady() {
        return true;
    }

    @Override
    public @NotNull Collection<ChunkPlace> chunks() {
        return Set.of(this.chunk);
    }

    @Override
    public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
        return !chunk.equals(this.chunk) ? List.of()
                : List.of(new Placed("test:chair none 0.0 -1", chunk.x() * 16 + 8, 70, chunk.z() * 16 + 8, List.of(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)));
    }

    @Override
    public @NotNull Collection<ChunkPlace> changed() {
        return List.of();
    }
}
