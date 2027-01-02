package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Region files that say more of a world than which blocks it has. For one thread at a time. */
public interface DetailSource extends Closeable {

    @NotNull Path file(int regionX, int regionZ);

    /** When each chunk of a region was last saved, in seconds. Zero: never. Null: there is no such region. */
    int @Nullable [] savedAt(int regionX, int regionZ) throws IOException;

    /** What a chunk holds of these kinds. Null when it holds nothing at all. */
    @Nullable List<BlockDetail> details(int chunkX, int chunkZ, @NotNull Set<BlockDetail.Kind> sought) throws IOException;

    /** Gives back memory that only reading needs. Whoever reads again gets it anew. */
    void relax();
}
