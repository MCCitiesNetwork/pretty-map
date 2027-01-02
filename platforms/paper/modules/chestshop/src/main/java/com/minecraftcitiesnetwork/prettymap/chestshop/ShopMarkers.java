package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import com.minecraftcitiesnetwork.prettymap.shops.Offer;
import io.paradaux.treasury.api.market.ShopResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns shops into points. The name has the item first, so that the search finds it, and then the price of one: the
 * search lists equal items by that, so the cheapest comes first.
 *
 * @param money writes an amount as the server does everywhere
 */
record ShopMarkers(@NotNull ShopSettings settings, @NotNull Messages words, @NotNull Function<BigDecimal, String> money) {

    /**
     * Null for a shop that is not to be shown.
     *
     * @param world all names of the world it is in, the usual one first
     */
    @Nullable Marker of(@NotNull List<String> world, @NotNull ShopResult shop) {
        Offer offer = new Offer(shop.batchQty(), shop.buyPrice(), shop.sellPrice(), shop.currentStock(), shop.estimatedCapacity());
        boolean isUseful = offer.canBuy() || offer.canSell();
        if (shop.adminShop() && !this.settings.showsAdminShops() || !isUseful && !this.settings.showsUseless()
                || !isShown(world, shop)) {
            return null;
        }
        Map<String, String> values = values(world.getFirst(), shop, offer);
        String name = this.settings.text().title(values);
        Marker.Builder marker = Marker.point(shop.signX() + .5, shop.signY() + .5, shop.signZ() + .5)
                .label(name.isEmpty() ? item(shop) : name).detail(this.settings.text().details(values, Marker::plain))
                .size(this.settings.size())
                .importance(offer.importance()).distance(0, this.settings.farthest());
        return SettingReader.wear(marker, isUseful ? this.settings.icon() : this.settings.uselessIcon(), Map.of()).build();
    }

    private boolean isShown(@NotNull List<String> world, @NotNull ShopResult shop) {
        ShownFilter filter = this.settings.filter();
        if (filter.showsAll()) {
            return true;
        }
        List<String> owners = shop.adminShop() ? List.of("server")
                : Stream.of(shop.shopOwnerUuid(), shop.ownerName()).filter(Objects::nonNull).map(Object::toString).toList();
        return filter.shows(world, owners, Stream.of(shop.itemKey(), shop.itemName(), shop.material())
                .filter(Objects::nonNull).map(item -> "item:" + item).toList());
    }

    /** What is not known or must not be shown is not in it. */
    private @NotNull Map<String, String> values(@NotNull String world, @NotNull ShopResult shop, @NotNull Offer offer) {
        Map<String, String> values = offer.values(this.words, this.money);
        values.put("item", item(shop));
        values.put("world", world);
        if (shop.adminShop()) {
            values.put("owner", this.words.of("cards.server-shop"));
        } else if (this.settings.showsOwners() && shop.ownerName() != null && !shop.ownerName().isBlank()) {
            values.put("owner", shop.ownerName());
        }
        return values;
    }

    private static @NotNull String item(@NotNull ShopResult shop) {
        return shop.itemName() == null || shop.itemName().isBlank() ? shop.itemKey() : shop.itemName();
    }
}
