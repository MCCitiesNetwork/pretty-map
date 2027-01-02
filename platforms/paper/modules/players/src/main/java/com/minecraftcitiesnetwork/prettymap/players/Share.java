package com.minecraftcitiesnetwork.prettymap.players;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** How much the map shows of a player, from nothing to everything. */
enum Share {
    HIDDEN, PIN, FULL;

    /**
     * @param chosen null for somebody who never chose
     * @param atFirst what counts for those
     * @param atMost what nobody gets beyond
     */
    static @NotNull Share of(@Nullable Share chosen, @NotNull Share atFirst, @NotNull Share atMost) {
        Share wanted = chosen == null ? atFirst : chosen;
        return wanted.compareTo(atMost) > 0 ? atMost : wanted;
    }
}
