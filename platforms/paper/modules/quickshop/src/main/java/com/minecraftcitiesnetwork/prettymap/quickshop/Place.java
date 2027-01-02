package com.minecraftcitiesnetwork.prettymap.quickshop;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Where a shop is. This names it, as QuickShop gives a shop its id only after the first events about it. */
record Place(@NotNull NamespacedKey world, int x, int y, int z) {

    /** Null when its world is not loaded. Any thread. */
    static @Nullable Place of(@Nullable Location location) {
        return location == null || !location.isWorldLoaded() ? null
                : new Place(location.getWorld().getKey(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    @NotNull String id() {
        return this.x + "," + this.y + "," + this.z;
    }
}
