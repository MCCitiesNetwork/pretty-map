package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Copies of loaded chunks. The main thread adds and forgets them, and the thread of the map reads what is in them.
 *
 * @param <C> a copy, as the server makes it
 */
final class ChunkCopies<C> {

    private final Function<C, List<ChunkSection>> reader;
    /** Those that nobody has read yet. */
    private final Map<ChunkPlace, C> unread = new ConcurrentHashMap<>();
    /** What the copies showed, for as long as the chunk is loaded and newer than its file. */
    private final Map<ChunkPlace, List<ChunkSection>> newest = new ConcurrentHashMap<>();
    /** Places that were read and not handed out yet. Only the thread of the map uses it. */
    private Set<ChunkPlace> read = new LinkedHashSet<>();

    /** @param reader takes a while, and runs on the thread of the map */
    ChunkCopies(@NotNull Function<C, List<ChunkSection>> reader) {
        this.reader = reader;
    }

    void add(@NotNull ChunkPlace place, @NotNull C copy) {
        this.unread.put(place, copy);
    }

    /** The chunk is unloaded. From here on its file knows best. */
    void forget(@NotNull ChunkPlace place) {
        // In this order, as reading a copy moves it from the first to the second
        this.unread.remove(place);
        this.newest.remove(place);
    }

    /** Reads all copies that are new, and returns their places. When it throws, the next call returns them. */
    @NotNull Collection<ChunkPlace> read() {
        this.unread.forEach((place, copy) -> {
            List<ChunkSection> sections;
            try {
                sections = this.reader.apply(copy);
            } catch (RuntimeException ex) {
                // It must not keep the others waiting for good. The chunk is copied again before long
                this.unread.remove(place, copy);
                throw ex;
            }
            this.unread.computeIfPresent(place, (key, now) -> {
                if (now != copy) {
                    // There is a newer one already, which is next
                    return now;
                }
                // While this runs, nobody can forget the chunk. If that has happened already, this does not run
                this.newest.put(place, sections);
                this.read.add(place);
                return null;
            });
        });
        Collection<ChunkPlace> all = this.read;
        this.read = new LinkedHashSet<>();
        return all;
    }

    /** Null when there is no copy, or nobody has read it yet. */
    @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace place) {
        return this.newest.get(place);
    }
}
