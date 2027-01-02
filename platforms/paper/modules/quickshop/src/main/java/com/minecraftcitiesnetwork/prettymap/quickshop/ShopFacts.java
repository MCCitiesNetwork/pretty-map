package com.minecraftcitiesnetwork.prettymap.quickshop;

import java.math.BigDecimal;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the map has to know of a shop. How much is in it stands in {@link Count}.
 *
 * @param world    all names of its world, the usual one first
 * @param amount   how many items change hands at once
 * @param price    of so many
 * @param isBuying whether players sell there
 * @param isFrozen whether nobody can trade there now
 * @param name     empty without one
 * @param owner    empty when nobody knows the name
 * @param ownerId  as lists such as {@code hide} may name the owner, too
 * @param currency empty for the usual one
 */
record ShopFacts(@NotNull Place place, @NotNull List<String> world, @NotNull ItemFacts item, int amount, @NotNull BigDecimal price, boolean isBuying,
                 boolean isFrozen, boolean isUnlimited, @NotNull String name, @NotNull String owner,
                 @NotNull String ownerId, @NotNull String currency) {

    boolean needs(@Nullable Count count) {
        return !this.isUnlimited && (count == null || (this.isBuying ? count.space() : count.stock()) < 0);
    }
}
