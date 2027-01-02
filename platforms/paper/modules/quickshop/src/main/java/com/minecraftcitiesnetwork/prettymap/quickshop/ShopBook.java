package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** All shops as the map knows them. For one thread only. */
final class ShopBook {

    /** Makes the marker of a shop, or null for one that is not to be shown. */
    @FunctionalInterface
    interface Look {

        @Nullable Marker of(@NotNull ShopFacts shop, @Nullable Count count);
    }

    private final Map<Place, ShopFacts> shops = new HashMap<>();
    /** Also of shops that are not read yet, as QuickShop counts before it tells of a new one. */
    private final Map<Place, Count> counts = new HashMap<>();
    private final Map<Place, Marker> shown = new HashMap<>();
    private final Set<Place> changed = new HashSet<>();

    /** @param all empty for shops that are not for everybody to find */
    void replaceAll(@NotNull Map<Place, Optional<ShopFacts>> all) {
        this.shops.clear();
        all.forEach((place, shop) -> shop.ifPresent(told -> this.shops.put(place, told)));
        this.counts.keySet().retainAll(all.keySet());
    }

    /** @param shop null when it is gone, or not for everybody to find */
    void change(@NotNull Place place, @Nullable ShopFacts shop) {
        if (shop == null) {
            this.shops.remove(place);
        } else {
            this.shops.put(place, shop);
        }
        this.changed.add(place);
    }

    void count(@NotNull Place place, @NotNull Count count) {
        this.counts.merge(place, count, Count::then);
        this.changed.add(place);
    }

    /** What the database says counts only until QuickShop has counted itself. */
    void countBefore(@NotNull Place place, @NotNull Count count) {
        this.counts.merge(place, count, (now, before) -> before.then(now));
        this.changed.add(place);
    }

    /** Whether how much is in a shop matters, and nobody knows it. */
    boolean lacksCount(@NotNull Place place) {
        ShopFacts shop = this.shops.get(place);
        return shop != null && shop.needs(this.counts.get(place));
    }

    /** What looks different since the last time. Empty for markers that go. */
    @NotNull Map<Place, Optional<Marker>> takeChanges(@NotNull Look look) {
        Map<Place, Optional<Marker>> different = new HashMap<>();
        for (Place place : this.changed) {
            ShopFacts shop = this.shops.get(place);
            Marker marker = shop == null ? null : look.of(shop, this.counts.get(place));
            Marker before = marker == null ? this.shown.remove(place) : this.shown.put(place, marker);
            if (marker == null ? before != null : !marker.equals(before)) {
                different.put(place, Optional.ofNullable(marker));
            }
        }
        this.changed.clear();
        return different;
    }

    /** All markers, each made anew. */
    @NotNull Map<Place, Marker> takeAll(@NotNull Look look) {
        this.changed.clear();
        this.shown.clear();
        this.shops.forEach((place, shop) -> {
            Marker marker = look.of(shop, this.counts.get(place));
            if (marker != null) {
                this.shown.put(place, marker);
            }
        });
        return Map.copyOf(this.shown);
    }
}
