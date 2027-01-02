package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the map needs of a claim, so that another thread can go on with it.
 *
 * @param key different for each claim and each part of one
 * @param id its number in GriefPrevention
 * @param owner null for an administrative claim
 * @param isPart whether it is a subdivision
 * @param parts how many subdivisions it has
 * @param hasHeights whether it ends at its lowest and highest block, and does not go on to the sky
 */
record Land(@NotNull String key, @NotNull String id, @Nullable UUID owner, boolean isPart, int parts,
            @NotNull List<Shape.Corner> corners, int low, int high, boolean hasHeights, @NotNull Trust trust) {
}
