package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * Has each region file of new land read once as a whole before its chunks are. Where the system has no memory left to keep it until then, the chunks come from the disk as they did before,
 * and no file is read as a whole again. Any thread may use it.
 */
final class WholeRegions {

    /** {@link com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder#readWhole}. */
    interface Reader {

        long readWhole(int regionX, int regionZ) throws IOException;
    }

    private final Map<ChunkPlace, Boolean> read = new ConcurrentHashMap<>();

    /** Waits while another thread reads the same file. */
    void bring(@NotNull ChunkPlace region, @NotNull Reader reader) {
        this.read.computeIfAbsent(region, place -> {
            try {
                reader.readWhole(place.x(), place.z());
            } catch (IOException ex) {
                // Whoever reads the chunks will say what is wrong
            }
            return true;
        });
    }

    void clear() {
        this.read.clear();
    }
}
