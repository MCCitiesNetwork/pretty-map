package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.build.Props;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
    boolean see(@NotNull ChunkPlace chunk, @NotNull List<Piece> now) {
        this.seen.add(chunk);
        List<Piece> before = now.isEmpty() ? this.pieces.remove(chunk) : this.pieces.put(chunk, now);
        return !now.equals(before == null ? List.of() : before);
    }

    @NotNull Set<ChunkPlace> withPieces() {
        return this.pieces.keySet();
    }

    @NotNull List<Piece> pieces(@NotNull ChunkPlace chunk) {
        return this.pieces.getOrDefault(chunk, List.of());
    }

    /** Works out again what the map shows of a chunk. */
    void place(@NotNull ChunkPlace chunk, @NotNull Function<Piece.Values, @Nullable Look> looks) {
        List<Placed> now = pieces(chunk).stream().map(piece -> {
            Look look = looks.apply(piece.values());
            return look == null ? null : look.place(piece);
        }).filter(Objects::nonNull).toList();
        List<Placed> before = now.isEmpty() ? this.placed.remove(chunk) : this.placed.put(chunk, now);
        if (!now.equals(before == null ? List.of() : before)) {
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
        return this.placed.getOrDefault(chunk, List.of());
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
