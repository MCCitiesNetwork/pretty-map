package com.minecraftcitiesnetwork.prettymap.nexo;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.jetbrains.annotations.NotNull;

/** Reads those of the notes on a piece of furniture that say how it looks. Main thread only. */
final class Notes {

    private static final String NEXO = "nexo";
    /** How far a plant has grown changes all the time, and what somebody put into furniture can be a lot. */
    private static final Set<String> UNSEEN = Set.of("evolution", "storage", "personal_storage", "music_disc", "display_name");

    /** Pieces of one kind mostly have the same notes, and looking for them here takes far less than reading them. */
    private static final int KEPT = 4000;

    /** What was read before, by all notes there were, the one longest unused first. */
    private final Map<PersistentDataContainer, Piece.Values> read = new LinkedHashMap<>(16, .75F, true) {
        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<PersistentDataContainer, Piece.Values> eldest) {
            return size() > KEPT;
        }
    };

    @NotNull Piece.Values of(@NotNull PersistentDataContainer all) throws IOException {
        Piece.Values known = this.read.get(all);
        if (known == null) {
            known = seenOf(all);
            // A copy, as those of an entity can change
            this.read.put(copyOf(all), known);
        }
        return known;
    }

    private static @NotNull PersistentDataContainer copyOf(@NotNull PersistentDataContainer all) {
        PersistentDataContainer copy = all.getAdapterContext().newPersistentDataContainer();
        all.copyTo(copy, true);
        return copy;
    }

    private static @NotNull Piece.Values seenOf(@NotNull PersistentDataContainer all) throws IOException {
        PersistentDataContainer seen = copyOf(all);
        for (NamespacedKey key : all.getKeys()) {
            if (!key.getNamespace().equals(NEXO) || UNSEEN.contains(key.getKey())) {
                seen.remove(key);
            }
        }
        return new Piece.Values(seen.serializeToBytes());
    }
}
