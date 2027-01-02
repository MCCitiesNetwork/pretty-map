package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.Collection;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** What stands in a world without being a block. The thread of the map asks, so answers have to come at once. */
public interface Props {

    Props NONE = new Props() {

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public @NotNull Collection<ChunkPlace> chunks() {
            return List.of();
        }

        @Override
        public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
            return List.of();
        }

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return List.of();
        }
    };

    /**
     * One of them.
     *
     * @param model what it looks like, as {@link com.minecraftcitiesnetwork.prettymap.shape.ItemLook#toString} has it
     * @param x     where its middle is, in blocks, as the next two
     * @param turn  where its own directions go, and how far: three numbers for its east, three for up, three for south
     */
    record Placed(@NotNull String model, double x, double y, double z, @NotNull List<Float> turn) {
    }

    /** False while nobody knows yet what there is. The world is not drawn until then. */
    boolean isReady();

    /** All chunks with something in them. */
    @NotNull Collection<ChunkPlace> chunks();

    @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk);

    /** The chunks that may be different since this was last asked. */
    @NotNull Collection<ChunkPlace> changed();
}
