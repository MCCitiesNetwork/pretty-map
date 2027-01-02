package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.city.LampLight;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What to look for in saved chunks besides the kinds of their blocks. Whoever reads them to draw them does it in the same go, as unpacking a chunk
 * takes most of the time.
 *
 * @param kinds       blocks with a look of their own
 * @param withoutText leaves out of those what players wrote, on any thread
 * @param lamps       only the thread that draws may ask
 */
record Sought(@NotNull Set<BlockDetail.Kind> kinds, @NotNull UnaryOperator<List<BlockDetail>> withoutText, @NotNull Lamps lamps) {

    static final Sought NOTHING = new Sought(Set.of(), all -> all, (chunk, savedAt) -> null);

    /** Which chunks to look for lamps in. */
    @FunctionalInterface
    interface Lamps {

        /** What {@link LampLight} needs to know for this chunk. Null when nobody has to look there. */
        @Nullable Looks looksFor(@NotNull ChunkPlace chunk, int savedAt);
    }
}
