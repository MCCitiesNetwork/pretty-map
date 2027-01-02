package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The chunks that the server has in memory, which are newer than its files. Only the thread of the map asks. */
public interface LiveChunks {

    /** For when there is no server: everything comes from the files. */
    LiveChunks NONE = new LiveChunks() {

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return List.of();
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return null;
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return false;
        }
    };

    /** The chunks whose blocks may be others than when this was last asked. May name some that are not. */
    @NotNull Collection<ChunkPlace> changed();

    /**
     * The blocks of a chunk as they are now, in the same form as in the files. Null when only the file knows.
     *
     * @throws IOException when it changed in just this moment. Asking again a little later helps
     */
    @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) throws IOException;

    /** Whether {@link #blocks} knows this chunk, so that nobody needs to read it from the file. */
    boolean holds(@NotNull ChunkPlace chunk);

    /** Which kinds of blocks {@link #details} tells of from now on. */
    default void seekDetails(@NotNull Set<BlockDetail.Kind> kinds) {
    }

    /**
     * Has the server say which blocks have a look of their own in a chunk that it has in memory. The answer comes later, from
     * {@link #details}, or never when the chunk is gone by then.
     */
    default void askForDetails(@NotNull ChunkPlace chunk) {
    }

    /** The answers that came since this was last asked: all such blocks of a chunk. */
    default @NotNull Map<ChunkPlace, List<BlockDetail>> details() {
        return Map.of();
    }

    /** The same as {@link #askForDetails} for what hangs or stands there without being a block. The answer comes from {@link #entities}. */
    default void askForEntities(@NotNull ChunkPlace chunk) {
    }

    /** What hangs or stands in each chunk where something came or went, or where somebody asked. */
    default @NotNull Map<ChunkPlace, List<Entity>> entities() {
        return Map.of();
    }

    /** What maps in frames show right now, by their numbers: some of those that {@link #entities} told of. Files know the others. */
    default @NotNull Map<Integer, Painted> maps() {
        return Map.of();
    }

    /** The paintings that the world can have, by name, each as {@link EntityLooks#modelOf} writes it. Also how blocks are that say nothing of their properties, as {@link DisplayLooks#of} wants it. */
    default @NotNull Map<String, String> paintings() {
        return Map.of();
    }

    /**
     * What a map shows.
     *
     * @param colours as in {@link com.minecraftcitiesnetwork.prettymap.anvil.SavedMap#colours}
     * @param at      when that was, in milliseconds
     */
    record Painted(byte @NotNull [] colours, long at) {
    }

    /**
     * Something that is no block.
     *
     * @param looks all that can be seen of it: a frame and the item in it are two
     */
    record Entity(@NotNull UUID id, @NotNull List<BlockDetail> looks) {
    }
}
