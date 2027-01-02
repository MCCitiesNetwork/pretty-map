package com.minecraftcitiesnetwork.prettymap.playerwarps;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the map needs of a warp, so that another thread can go on with it. Texts are as PlayerWarps has them, with colours.
 *
 * @param command its name in commands
 * @param owner null for a warp of the server
 * @param categories by the names they have in files
 * @param price what the owner of the warp takes, or 0
 * @param created in milliseconds
 * @param sponsored null when it is not. Otherwise the message, which may be empty
 */
record Place(long id, @NotNull String name, @NotNull String command, @Nullable UUID owner, @NotNull String ownerName,
             @NotNull List<Category> categories, @NotNull String description, double x, double y, double z,
             int visits, double rating, int ratings, @NotNull String stars, long favourites, double price, long created,
             @Nullable String sponsored, boolean needsPassword, boolean needsInvitation, boolean isSafe) {

    record Category(@NotNull String id, @NotNull String name) {
    }
}
