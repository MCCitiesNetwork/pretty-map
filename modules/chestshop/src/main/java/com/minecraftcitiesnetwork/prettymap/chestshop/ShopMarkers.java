package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import io.paradaux.treasury.api.market.ShopResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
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
record ShopMarkers(@NotNull ShopSettings settings, @NotNull Function<BigDecimal, String> money) {

    private static final BigDecimal LEAST = new BigDecimal("0.01");

    /**
     * Null for a shop that is not to be shown.
     *
     * @param world all names of the world it is in, the usual one first
     */
    @Nullable Marker of(@NotNull List<String> world, @NotNull ShopResult shop) {
        boolean isEmpty = shop.currentStock() != null && shop.currentStock() < shop.batchQty();
        boolean isFull = shop.estimatedCapacity() != null && shop.estimatedCapacity() < shop.batchQty();
        boolean canBuy = shop.buyPrice() != null && !isEmpty;
        boolean canSell = shop.sellPrice() != null && !isFull;
        if (shop.adminShop() && !this.settings.showsAdminShops() || !canBuy && !canSell && !this.settings.showsUseless()
                || !isShown(world, shop)) {
            return null;
        }
        Map<String, String> values = values(world.getFirst(), shop, isEmpty, isFull);
        String name = this.settings.text().title(values);
        Marker.Builder marker = Marker.point(shop.signX() + .5, shop.signY() + .5, shop.signZ() + .5)
                .label(name.isEmpty() ? item(shop) : name).detail(this.settings.text().details(values, Marker::plain))
                .size(this.settings.size())
                // Where there is no room for all, and in the search: after places and plots, and first what can be bought
                .importance(canBuy ? -1 : canSell ? -2 : -3).distance(0, this.settings.farthest());
        return SettingReader.wear(marker, canBuy || canSell ? this.settings.icon() : this.settings.uselessIcon(), Map.of()).build();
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
    private @NotNull Map<String, String> values(@NotNull String world, @NotNull ShopResult shop, boolean isEmpty, boolean isFull) {
        Map<String, String> values = new HashMap<>(Map.of("item", item(shop), "world", world,
                "amount", String.valueOf(shop.batchQty())));
        if (shop.sellPrice() != null) {
            values.put("price", "(buys for " + each(shop, shop.sellPrice()) + ")");
            values.put("each", each(shop, shop.sellPrice()));
            values.put("sellprice", this.money.apply(shop.sellPrice()));
            values.put("sell", deal(shop, shop.sellPrice()) + (isFull ? " (full)" : ""));
        }
        if (shop.buyPrice() != null) {
            values.put("price", each(shop, shop.buyPrice()));
            values.put("each", each(shop, shop.buyPrice()));
            values.put("buyprice", this.money.apply(shop.buyPrice()));
            values.put("buy", deal(shop, shop.buyPrice()) + (isEmpty ? " (sold out)"
                    : shop.currentStock() == null ? "" : " (" + shop.currentStock() + " in stock)"));
            if (shop.currentStock() != null) {
                values.put("stock", String.valueOf(shop.currentStock()));
            }
        }
        if (shop.adminShop()) {
            values.put("owner", "Server shop");
        } else if (this.settings.showsOwners() && shop.ownerName() != null && !shop.ownerName().isBlank()) {
            values.put("owner", shop.ownerName());
        }
        return values;
    }

    private static @NotNull String item(@NotNull ShopResult shop) {
        return shop.itemName() == null || shop.itemName().isBlank() ? shop.itemKey() : shop.itemName();
    }

    private @NotNull String deal(@NotNull ShopResult shop, @NotNull BigDecimal price) {
        return shop.batchQty() + " for " + this.money.apply(price);
    }

    private @NotNull String each(@NotNull ShopResult shop, @NotNull BigDecimal price) {
        BigDecimal one = price.divide(BigDecimal.valueOf(Math.max(1, shop.batchQty())), 2, RoundingMode.HALF_UP);
        // Without what stands between thousands, or 1,200 would be listed before 900
        return this.money.apply(price.signum() > 0 ? one.max(LEAST) : one).replaceAll("(?<=\\d)[,' ](?=\\d{3})", "");
    }
}
