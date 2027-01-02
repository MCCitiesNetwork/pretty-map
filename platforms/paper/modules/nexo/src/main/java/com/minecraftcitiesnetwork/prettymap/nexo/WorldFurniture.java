package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.build.Props;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/** All furniture of one world. The main thread changes it, and the thread of the map reads it. */
final class WorldFurniture implements Props {

    /** Main thread only, as is what follows. */
    private final Map<ChunkPlace, List<Piece>> pieces = new HashMap<>();
    /** Chunks that were seen in the server's memory, which knows better than the files. */
    private final Set<ChunkPlace> seen = new HashSet<>();
    private final Map<ChunkPlace, List<Placed>> placed = new ConcurrentHashMap<>();
    private final Set<ChunkPlace> changed = ConcurrentHashMap.newKeySet();
    private final Runnable whenWanted;
    /** Main thread only. Whether the map wants this world. For all others nobody has to look at anything. */
    private boolean isFollowed;
    private boolean isWanted;
    private volatile boolean isReady;

    /** @param whenWanted called once, by the thread of the map, when that is about to draw this world */
    WorldFurniture(@NotNull Runnable whenWanted) {
        this.whenWanted = whenWanted;
    }

    void follow() {
        this.isFollowed = true;
    }

    boolean isFollowed() {
        return this.isFollowed;
    }

    /** Takes what was read from the files of the world. */
    void addSaved(@NotNull Map<ChunkPlace, List<Piece>> saved) {
        saved.forEach((chunk, found) -> {
            if (!this.seen.contains(chunk)) {
                this.pieces.put(chunk, found);
            }
        });
    }

    /** Takes what stands in a chunk now. Returns whether that is anything else than before. */
    boolean see(@NotNull ChunkPlace chunk, @NotNull Changes<Piece> now) {
        this.seen.add(chunk);
        if (now.isSameAs(pieces(chunk))) {
            return false;
        }
        put(this.pieces, chunk, now.all());
        return true;
    }

    private static <T> void put(@NotNull Map<ChunkPlace, List<T>> to, @NotNull ChunkPlace chunk, @NotNull List<T> now) {
        if (now.isEmpty()) {
            to.remove(chunk);
        } else {
            to.put(chunk, now);
        }
    }

    @NotNull Set<ChunkPlace> withPieces() {
        return this.pieces.keySet();
    }

    @NotNull List<Piece> pieces(@NotNull ChunkPlace chunk) {
        return this.pieces.getOrDefault(chunk, List.of());
    }

    /** What the map shows of a chunk. */
    @NotNull List<Placed> placed(@NotNull ChunkPlace chunk) {
        return this.placed.getOrDefault(chunk, List.of());
    }

    /** Takes what the map shows of a chunk from now on. */
    void place(@NotNull ChunkPlace chunk, @NotNull Changes<Placed> now) {
        if (!now.isSameAs(placed(chunk))) {
            put(this.placed, chunk, now.all());
            this.changed.add(chunk);
        }
    }

    void setReady() {
        this.isReady = true;
    }

    @Override
    public boolean isReady() {
        if (!this.isWanted) {
            this.isWanted = true;
            this.whenWanted.run();
        }
        return this.isReady;
    }

    @Override
    public @NotNull Collection<ChunkPlace> chunks() {
        return Set.copyOf(this.placed.keySet());
    }

    @Override
    public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
        return placed(chunk);
    }

    @Override
    public @NotNull Collection<ChunkPlace> changed() {
        Set<ChunkPlace> now = new HashSet<>();
        // One by one, as others may come meanwhile
        for (ChunkPlace chunk : this.changed) {
            if (this.changed.remove(chunk)) {
                now.add(chunk);
            }
        }
        return now;
    }
}
