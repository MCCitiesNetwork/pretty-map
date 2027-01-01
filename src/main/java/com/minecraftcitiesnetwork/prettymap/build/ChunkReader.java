package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import java.io.IOException;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gets the blocks of chunks for one drawing, from the server's memory or else from its files, and writes into the
 * ledger what it got. Chunks that are not as the ledger said are remembered, as other patches were drawn without that.
 */
final class ChunkReader {

    private static final int SECOND = 1000;

    private final RegionFolder regions;
    private final ReadAhead ahead;
    private final SharedChunks shared;
    private final LiveChunks live;
    private final ChunkLedger ledger;
    private final Set<BlockDetail.Kind> sought;
    private final UnaryOperator<List<BlockDetail>> withoutText;
    private final Map<ChunkPlace, WorldDetails.Found> found = new HashMap<>();
    /** When the chunks of each region were saved, as of the start of this drawing. */
    private final Map<ChunkPlace, int[]> savedAt = new HashMap<>();
    private final Set<ChunkPlace> changed = new HashSet<>();
    private final Map<ChunkPlace, Set<BlockDetail.Kind>> withDetails = new HashMap<>();
    private IOException failure;

    /**
     * @param ahead  has some chunks already. Null: there is nothing like that
     * @param shared keeps chunks for the next drawing. Null: there is no use in that
     * @param sought which blocks with a look of their own to look for in the same go, as {@link #found} gives them
     * @param withoutText leaves out of those what players wrote
     */
    ChunkReader(@NotNull RegionFolder regions, @Nullable ReadAhead ahead, @Nullable SharedChunks shared,
                @NotNull LiveChunks live, @NotNull ChunkLedger ledger, @NotNull Set<BlockDetail.Kind> sought, @NotNull UnaryOperator<List<BlockDetail>> withoutText) {
        this.regions = regions;
        this.ahead = ahead;
        this.shared = shared;
        this.live = live;
        this.ledger = ledger;
        this.sought = sought;
        this.withoutText = withoutText;
    }

    /** Empty when there is no such chunk, or when it cannot be read. */
    @NotNull List<ChunkSection> read(int x, int z) {
        try {
            ChunkPlace chunk = new ChunkPlace(x, z);
            List<ChunkSection> sections = this.live.blocks(chunk);
            int now = (int) (System.currentTimeMillis() / SECOND);
            int savedAt = -now;
            SharedChunks.Shared known = null;
            ReadAhead.Saved saved = null;
            if (sections == null) {
                saved = this.ahead == null ? null : this.ahead.take(chunk);
                savedAt = saved == null ? savedAt(x, z) : saved.savedAt();
                known = this.shared == null ? null : this.shared.at(chunk, savedAt);
                WorldDetails.Found details = null;
                if (saved != null) {
                    sections = saved.sections();
                    details = saved.found();
                } else if (known != null) {
                    sections = known.sections();
                } else if (savedAt != 0) {
                    RegionFolder.Detailed all = this.regions.detailedChunk(x, z, this.sought);
                    sections = all == null ? null : all.sections();
                    details = WorldDetails.Found.in(all, savedAt, now, this.withoutText);
                }
                if (details != null) {
                    this.found.put(chunk, details);
                }
            }
            int fingerprint = saved != null ? saved.fingerprint() : known != null ? known.fingerprint() : fingerprint(sections);
            if (this.shared != null && known == null && savedAt > 0 && sections != null) {
                this.shared.add(chunk, new SharedChunks.Shared(savedAt, sections, fingerprint), now);
            }
            if (this.ledger.look(x, z, savedAt, fingerprint)) {
                this.changed.add(chunk);
                if (savedAt < 0) {
                    this.withDetails.put(chunk, kindsIn(sections));
                }
            }
            return sections == null ? List.of() : sections;
        } catch (IOException ex) {
            this.failure = ex;
            return List.of();
        }
    }

    private int savedAt(int x, int z) throws IOException {
        ChunkPlace region = new ChunkPlace(x >> 5, z >> 5);
        if (!this.savedAt.containsKey(region)) {
            this.savedAt.put(region, this.regions.savedAt(region.x(), region.z()));
        }
        int[] times = this.savedAt.get(region);
        return times == null ? 0 : times[(x & 31) + (z & 31) * 32];
    }

    static int fingerprint(@Nullable List<ChunkSection> sections) {
        int sum = 1;
        if (sections != null) {
            for (ChunkSection section : sections) {
                sum = sum * 31 + section.fingerprint();
            }
        }
        return sum;
    }

    /** What the saved chunks know of their blocks besides their kinds. Chunks that nobody had to read for this are not in it. */
    @NotNull Map<ChunkPlace, WorldDetails.Found> found() {
        return this.found;
    }

    /** The chunks that are others than the ledger said. */
    @NotNull Set<ChunkPlace> changed() {
        return this.changed;
    }

    private static @NotNull Set<BlockDetail.Kind> kindsIn(@Nullable List<ChunkSection> sections) {
        Set<BlockDetail.Kind> all = EnumSet.noneOf(BlockDetail.Kind.class);
        for (ChunkSection section : sections == null ? List.<ChunkSection>of() : sections) {
            for (String kind : section.kinds()) {
                if (kind.startsWith("minecraft:player_")) {
                    all.add(BlockDetail.Kind.HEAD);
                } else if (kind.contains("_banner[")) {
                    all.add(BlockDetail.Kind.BANNER);
                } else if (kind.contains("_sign[")) {
                    all.add(BlockDetail.Kind.SIGN);
                }
            }
        }
        return all;
    }

    /** Whether a changed chunk is one that the server has in memory, with blocks of these kinds that may have a look of their own. */
    boolean mayHaveDetails(@NotNull ChunkPlace chunk, @NotNull Set<BlockDetail.Kind> kinds) {
        return !Collections.disjoint(this.withDetails.getOrDefault(chunk, Set.of()), kinds);
    }

    /** Null when everything could be read. */
    @Nullable IOException failure() {
        return this.failure;
    }
}
