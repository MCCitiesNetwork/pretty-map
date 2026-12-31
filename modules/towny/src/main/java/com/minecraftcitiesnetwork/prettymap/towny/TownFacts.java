package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What Towny tells of a town.
 *
 * @param ruined  since when it lies in ruins, in milliseconds, or null
 * @param founder null when that is not told
 * @param price   null when it is not for sale
 * @param land    by the names of worlds
 */
record TownFacts(@NotNull Facts facts, @Nullable UUID nation, boolean isCapital, @Nullable Long ruined, @Nullable String founder,
                 @Nullable Double price, @NotNull Rules rules, @NotNull Map<String, Land> land) {

    record Rules(boolean hasPvp, boolean hasFire, boolean hasMobs, boolean hasExplosions) {
    }

    /**
     * What it has in one world.
     *
     * @param plots    only those of kinds that are shown
     * @param outposts the blocks that Towny calls outposts
     */
    record Land(@NotNull Blocks blocks, @NotNull List<Plot> plots, @NotNull Set<Long> outposts) {
    }

    /**
     * @param block see {@link Blocks#at}
     * @param kind  as Towny writes it
     * @param price null when it is not for sale
     * @param group what it is sold together with, or null
     * @param owner null when that is not told or there is none
     */
    record Plot(long block, @NotNull String kind, @NotNull String name, @Nullable Double price, @Nullable UUID group,
                @Nullable String owner) {
    }
}
