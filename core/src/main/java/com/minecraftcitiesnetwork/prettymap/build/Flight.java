package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PatchView;
import com.minecraftcitiesnetwork.prettymap.store.EarlyPacker;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * A patch of new land whose chunks were read, and which another thread builds now. {@link WorldDrawing} makes them, and
 * writes down what comes out. Only {@link #build} may run on that other thread.
 */
final class Flight {

    /** In nanoseconds. */
    private final long start = System.nanoTime();
    private final WorldDrawing world;
    private final ChunkLedger.Place place;
    private final PatchView view;
    /** What was built in the patch before its chunks were read. */
    private final Set<ChunkPlace> built;
    /** What was built after that, which this drawing does not show. */
    private final Set<ChunkPlace> late = new HashSet<>();
    private final Map<ChunkPlace, WorldDetails.Found> found;
    private Map<ChunkPlace, List<ChunkSection>> chunks;
    private Map<PieceStore.Key, byte[]> packed = Map.of();

    Flight(@NotNull WorldDrawing world, @NotNull ChunkLedger.Place place, @NotNull PatchView view,
           @NotNull Set<ChunkPlace> built, @NotNull Map<ChunkPlace, List<ChunkSection>> chunks, @NotNull Map<ChunkPlace, WorldDetails.Found> found) {
        this.world = world;
        this.place = place;
        this.view = view;
        this.built = built;
        this.chunks = chunks;
        this.found = found;
    }

    @NotNull Patch build(@NotNull PatchBuilder builder, @NotNull EarlyPacker packer) {
        Map<ChunkPlace, List<ChunkSection>> read = this.chunks;
        // They are large, and nobody needs them after this
        this.chunks = null;
        Patch patch = builder.build(this.view, (x, z) -> read.getOrDefault(new ChunkPlace(x, z), List.of()));
        this.packed = packer.pack(patch.pieces());
        return patch;
    }

    /** The files that could be packed right after building. */
    @NotNull Map<PieceStore.Key, byte[]> packed() {
        return this.packed;
    }

    long start() {
        return this.start;
    }

    @NotNull WorldDrawing world() {
        return this.world;
    }

    @NotNull ChunkLedger.Place place() {
        return this.place;
    }

    @NotNull PatchView view() {
        return this.view;
    }

    @NotNull Set<ChunkPlace> built() {
        return this.built;
    }

    /** As {@link ChunkReader#found}. */
    @NotNull Map<ChunkPlace, WorldDetails.Found> found() {
        return this.found;
    }

    @NotNull Set<ChunkPlace> late() {
        return this.late;
    }
}
