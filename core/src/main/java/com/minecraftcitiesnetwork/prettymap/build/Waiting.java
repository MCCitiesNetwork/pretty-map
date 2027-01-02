package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The patches in which something was built, until they are drawn again. A patch is due at once when it had its rest.
 * Whoever has been due for longest comes first, so nobody can keep others waiting by building without pause.
 */
final class Waiting {

    /** Drawing one place takes at most about a tenth of the time. */
    private static final int REST_PER_COST = 8;
    /** Also after a drawing that was a lot of work, such as the first ones after a start. */
    private static final long LONGEST_REST = 4_000;

    /** @param dueAt in milliseconds */
    private record Entry(@NotNull Set<ChunkPlace> chunks, long dueAt) {
    }

    private final Map<ChunkLedger.Place, Entry> patches = new HashMap<>();
    private final Map<ChunkLedger.Place, Long> restUntil = new HashMap<>();
    /** A place is drawn at most this often, however quickly somebody builds there. */
    private long rest = DrawingRules.USUAL.rest();

    /** Places have another rest from now on. None of those that wait has to wait for the end of a longer one. */
    void setRest(long rest, long now) {
        this.rest = rest;
        long latest = now + Math.max(rest, LONGEST_REST);
        this.restUntil.replaceAll((patch, until) -> Math.min(until, latest));
        this.patches.replaceAll((patch, entry) -> entry.dueAt <= latest ? entry : new Entry(entry.chunks, latest));
    }

    /** @param later how many milliseconds it may take longer than usual */
    void add(@NotNull ChunkLedger.Place patch, @NotNull ChunkPlace chunk, long now, long later) {
        long dueAt = Math.max(now, this.restUntil.getOrDefault(patch, 0L)) + later;
        Entry entry = this.patches.get(patch);
        if (entry == null || entry.dueAt > dueAt) {
            entry = new Entry(entry == null ? new HashSet<>() : entry.chunks, dueAt);
            this.patches.put(patch, entry);
        }
        entry.chunks.add(chunk);
    }

    /** Null when nothing waits. */
    @Nullable ChunkLedger.Place first() {
        return this.patches.entrySet().stream().min(Comparator.comparingLong(entry -> entry.getValue().dueAt))
                .map(Map.Entry::getKey).orElse(null);
    }

    long dueAt(@NotNull ChunkLedger.Place patch) {
        return this.patches.get(patch).dueAt;
    }

    /** The chunks of a patch that wait, which do not do so any more. */
    @NotNull Set<ChunkPlace> take(@NotNull ChunkLedger.Place patch) {
        Entry entry = this.patches.remove(patch);
        return entry == null ? Set.of() : entry.chunks;
    }

    /** @param cost how many milliseconds of a processor core the drawing took */
    void rest(@NotNull ChunkLedger.Place patch, long now, long cost) {
        this.restUntil.values().removeIf(until -> until < now);
        this.restUntil.put(patch, now + Math.clamp(cost * REST_PER_COST, this.rest, Math.max(this.rest, LONGEST_REST)));
    }

    @NotNull Set<ChunkLedger.Place> patches() {
        return this.patches.keySet();
    }
}
