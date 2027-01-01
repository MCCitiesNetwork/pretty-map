package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An item that a shop trades.
 *
 * @param name  its kind first, so that the search lists all of a kind together, then the name that somebody gave it
 * @param about what else players read of it, such as its enchantments, or empty
 * @param stack how many of it make a full stack
 * @param words what lists such as {@code hide} call it
 */
record ItemFacts(@NotNull String name, @NotNull String about, int stack, @NotNull List<String> words, @Nullable ItemIcon icon) {
}
