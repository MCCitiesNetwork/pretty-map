package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.PatchView;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Remembers how the places looked where something was built not long ago, so that the next change there costs little. */
final class Views {

    /** Enough for about 30 places where somebody builds at the same time. With too little room each one is worked out anew. */
    private static final long MOST_BYTES = Math.min(96L << 20, Runtime.getRuntime().maxMemory() / 20);
    private static final long KEEP = 180_000;

    private record Kept(@NotNull PatchView view, int bytes, long since) {
    }

    /** The one that was not needed for longest stands first. */
    private final Map<ChunkLedger.Place, Kept> views = new LinkedHashMap<>();
    private long bytes;

    /** Gives a view away: whoever changes it has to bring it back when all went well. */
    @Nullable PatchView take(@NotNull ChunkLedger.Place patch) {
        Kept kept = this.views.remove(patch);
        this.bytes -= kept == null ? 0 : kept.bytes;
        return kept == null ? null : kept.view;
    }

    void keep(@NotNull ChunkLedger.Place patch, @NotNull PatchView view, long now) {
        take(patch);
        Kept kept = new Kept(view, view.bytes(), now);
        this.views.put(patch, kept);
        this.bytes += kept.bytes;
        tidy(now);
    }

    void tidy(long now) {
        Iterator<Kept> oldest = this.views.values().iterator();
        while (oldest.hasNext()) {
            Kept kept = oldest.next();
            if (this.bytes <= MOST_BYTES && now - kept.since < KEEP) {
                return;
            }
            this.bytes -= kept.bytes;
            oldest.remove();
        }
    }

    void clear() {
        this.views.clear();
        this.bytes = 0;
    }
}
