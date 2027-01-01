package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the saved chunks of one world on other threads, before the drawing asks for them. Only the thread that draws
 * may use it.
 */
final class ReadAhead {

    private static final int SECOND = 1000;

    /** @param savedAt when it was saved, in seconds. What is in it is as new as that, or newer */
    private record Coming(int savedAt, @NotNull Future<Saved> chunk) {
    }

    /**
     * @param sections    null when it is not saved any more
     * @param fingerprint of the sections, as working it out takes longer than all else that is done with them on the thread that draws
     * @param found       null when that cannot be read
     */
    record Saved(int savedAt, @Nullable List<ChunkSection> sections, int fingerprint, @Nullable WorldDetails.Found found) {
    }

    private final Path folder;
    private final RegionFolder times;
    private final ReadThreads threads;
    /** Each reads one chunk at a time, and keeps its room for the next. */
    private final Queue<RegionFolder> readers = new ConcurrentLinkedQueue<>();
    private final Map<ChunkPlace, Coming> coming = new HashMap<>();
    private final UnaryOperator<List<BlockDetail>> withoutText;
    private Set<BlockDetail.Kind> sought = Set.of();

    /** @param folder with the region files @param withoutText leaves out of what is found in a chunk what players wrote */
    ReadAhead(@NotNull Path folder, @NotNull ReadThreads threads, @NotNull UnaryOperator<List<BlockDetail>> withoutText) {
        this.withoutText = withoutText;
        this.folder = folder;
        this.times = new RegionFolder(folder);
        this.threads = threads;
    }

    /** Which blocks with a look of their own to look for in the same go. */
    void seek(@NotNull Set<BlockDetail.Kind> kinds) {
        if (!kinds.equals(this.sought)) {
            this.sought = kinds;
            clear();
        }
    }

    /**
     * From now on only these are needed, soonest first. Chunks that were read already are kept, unless they have been
     * saved again.
     */
    void need(@NotNull Collection<ChunkPlace> chunks) throws IOException {
        this.coming.entrySet().removeIf(one -> {
            boolean isLeft = !chunks.contains(one.getKey());
            if (isLeft) {
                one.getValue().chunk.cancel(false);
            }
            return isLeft;
        });
        Set<BlockDetail.Kind> kinds = this.sought;
        Map<ChunkPlace, int[]> regions = new HashMap<>();
        for (ChunkPlace place : new HashSet<>(chunks.stream().map(ReadAhead::regionOf).toList())) {
            regions.put(place, this.times.savedAt(place.x(), place.z()));
        }
        for (ChunkPlace chunk : chunks) {
            int[] savedAt = regions.get(regionOf(chunk));
            int now = savedAt == null ? 0 : savedAt[(chunk.x() & 31) + (chunk.z() & 31) * 32];
            Coming before = this.coming.get(chunk);
            if (now == 0) {
                this.coming.remove(chunk);
            } else if (before == null || before.savedAt != now) {
                // The time was looked up before the chunk is read, or nobody would notice a change in between
                this.coming.put(chunk, new Coming(now, this.threads.submit(() -> read(chunk, now, kinds))));
            }
        }
    }

    private static @NotNull ChunkPlace regionOf(@NotNull ChunkPlace chunk) {
        return new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5);
    }

    private @NotNull Saved read(@NotNull ChunkPlace chunk, int savedAt, @NotNull Set<BlockDetail.Kind> kinds) throws IOException {
        RegionFolder spare = this.readers.poll();
        RegionFolder reader = spare == null ? new RegionFolder(this.folder) : spare;
        try {
            int now = (int) (System.currentTimeMillis() / SECOND);
            RegionFolder.Detailed all = reader.detailedChunk(chunk.x(), chunk.z(), kinds);
            List<ChunkSection> sections = all == null ? null : all.sections();
            return new Saved(savedAt, sections, ChunkReader.fingerprint(sections), WorldDetails.Found.in(all, savedAt, now, this.withoutText));
        } finally {
            this.readers.add(reader);
        }
    }

    /** Null when it was not asked for, or does not exist. Waits when it is just being read. */
    @Nullable Saved take(@NotNull ChunkPlace chunk) throws IOException {
        Coming one = this.coming.get(chunk);
        if (one == null) {
            return null;
        }
        try {
            return one.chunk.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped while reading", ex);
        } catch (ExecutionException ex) {
            // The next try has to read it again
            this.coming.remove(chunk);
            throw new IOException("Could not read chunk " + chunk, ex.getCause());
        }
    }

    /** Gives the memory back. */
    void clear() {
        this.coming.values().forEach(one -> one.chunk.cancel(false));
        this.coming.clear();
        try {
            this.times.close();
        } catch (IOException ex) {
            // It was only read, so nothing is lost
        }
        for (RegionFolder reader = this.readers.poll(); reader != null; reader = this.readers.poll()) {
            try {
                reader.close();
            } catch (IOException ex) {
                // It was only read, so nothing is lost
            }
        }
    }
}
