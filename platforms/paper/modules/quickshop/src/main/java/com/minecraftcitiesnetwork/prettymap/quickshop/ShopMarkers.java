package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import com.minecraftcitiesnetwork.prettymap.shops.Offer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Turns shops into points. The name has the item first and then the price of one, as the search sorts by it. */
record ShopMarkers(@NotNull ShopSettings settings, @NotNull Messages words, @NotNull Pictures pictures) {

    private static final String DOT = "dot";

    /** Knows pictures of items. */
    @FunctionalInterface
    interface Pictures {

        /** As {@link ItemIcons#of}. */
        @Nullable String of(@NotNull ItemIcon icon, int colour, boolean hasCrown);
    }

    /** Null for a shop that is not to be shown. @param count null when nobody knows what is in it */
    @Nullable Marker of(@NotNull ShopFacts shop, @Nullable Count count) {
        if (shop.isUnlimited() && !this.settings.showsAdminShops() || !isWanted(shop)) {
            return null;
        }
        Offer offer = offer(shop, count);
        boolean isUseful = !shop.isFrozen() && (offer.canBuy() || offer.canSell());
        if (!isUseful && !this.settings.showsUseless()) {
            return null;
        }
        Map<String, String> values = values(shop, offer);
        String name = this.settings.text().title(values);
        Place place = shop.place();
        // On the chest, so that the icon does not stand in it
        Marker.Builder marker = Marker.point(place.x() + .5, place.y() + 1, place.z() + .5)
                .label(name.isEmpty() ? shop.item().name() : name).detail(this.settings.text().details(values, Marker::plain))
                .size(this.settings.size()).importance(isUseful ? offer.importance() : -3).distance(0, this.settings.farthest());
        return wear(marker, isUseful ? this.settings.icon() : this.settings.uselessIcon(), !isUseful ? this.settings.colourOfUseless()
                : shop.isBuying() ? this.settings.colourOfPurchases() : this.settings.colourOfSales(), shop.item().icon()).build();
    }

    private @NotNull Marker.Builder wear(@NotNull Marker.Builder marker, @NotNull String icon, int colour, @Nullable ItemIcon item) {
        if (!icon.equals(ShopSettings.ITEM)) {
            return icon.equals(DOT) ? marker.icon(DOT).colour(colour) : SettingReader.wear(marker, icon, Map.of());
        }
        String picture = item == null ? null : this.pictures.of(item, colour, false);
        return picture == null ? marker.icon(DOT).colour(colour) : marker.icon(picture);
    }

    private boolean isWanted(@NotNull ShopFacts shop) {
        ShownFilter filter = this.settings.filter();
        return filter.showsAll() || filter.shows(shop.world(), List.of(shop.isUnlimited() ? "server" : "", shop.owner(), shop.ownerId()),
                shop.item().words().stream().map(word -> "item:" + word).toList());
    }

    private static @NotNull Offer offer(@NotNull ShopFacts shop, @Nullable Count count) {
        boolean isCounted = count != null && !shop.isUnlimited();
        return new Offer(shop.amount(), shop.isBuying() ? null : shop.price(), shop.isBuying() ? shop.price() : null,
                isCounted ? items(count.stock(), shop.amount()) : null, isCounted ? items(count.space(), shop.amount()) : null);
    }

    private static @Nullable Integer items(int deals, int amount) {
        return deals < 0 ? null : (Integer) (int) Math.min(Integer.MAX_VALUE, (long) deals * amount);
    }

    /** What is not known or must not be shown is not in it. */
    private @NotNull Map<String, String> values(@NotNull ShopFacts shop, @NotNull Offer offer) {
        Function<BigDecimal, String> money = money(shop.currency());
        Map<String, String> values = offer.values(this.words, money);
        values.put("item", shop.item().name());
        values.put("about", shop.item().about());
        values.put("name", shop.name());
        values.put("world", shop.world().getFirst());
        int stack = shop.item().stack();
        if (stack > 1 && stack != shop.amount()) {
            BigDecimal price = shop.price().multiply(BigDecimal.valueOf(stack)).divide(BigDecimal.valueOf(shop.amount()), 2, RoundingMode.HALF_UP);
            values.put("stack", this.words.of("cards.deal", "amount", stack).replace("{price}", money.apply(price)));
        }
        if (shop.isFrozen()) {
            values.put("frozen", this.words.of("cards.frozen"));
        }
        if (shop.isUnlimited()) {
            values.put("owner", this.words.of("cards.server-shop"));
        } else if (this.settings.showsOwners() && !shop.owner().isBlank()) {
            values.put("owner", shop.owner());
        }
        return values;
    }

    private @NotNull Function<BigDecimal, String> money(@NotNull String currency) {
        Currency form = currency.isEmpty() ? this.settings.currency() : new Currency("{amount} " + currency);
        return price -> form.of(price.doubleValue(), this.words.language());
    }
}
