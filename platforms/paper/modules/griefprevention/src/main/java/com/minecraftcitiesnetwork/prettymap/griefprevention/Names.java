package com.minecraftcitiesnetwork.prettymap.griefprevention;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The names of players. Finding one may read a file, so each is looked up only once. For one thread only. */
final class Names {

    private final Function<UUID, @Nullable String> lookup;
    private final Map<UUID, Optional<String>> known = new HashMap<>();

    Names(@NotNull Function<UUID, @Nullable String> lookup) {
        this.lookup = lookup;
    }

    /** Empty for a player whose name nobody knows. */
    @NotNull Optional<String> of(@NotNull UUID player) {
        return this.known.computeIfAbsent(player, id -> Optional.ofNullable(this.lookup.apply(id)));
    }

    /** What to call somebody whom GriefPrevention trusts. */
    @NotNull String ofTrusted(@NotNull String who) {
        if (who.equals("public")) {
            return "everybody";
        }
        try {
            return of(UUID.fromString(who)).orElse("somebody unknown");
        } catch (IllegalArgumentException ex) {
            // A permission in brackets, or a name from long ago
            return who;
        }
    }
}
