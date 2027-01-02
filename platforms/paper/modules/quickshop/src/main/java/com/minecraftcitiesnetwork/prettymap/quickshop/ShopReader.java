package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.obj.QUser;
import com.ghostchu.quickshop.api.shop.IShopType;
import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.permission.BuiltInShopPermission;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Copies what is told of shops. Main thread only, as QuickShop calls events when somebody asks a shop. Never asks for its block or what
 * is in it, as that loads the chunk.
 */
final class ShopReader {

    /** Somebody who is no player here, so a shop treats them as it treats everybody. */
    private static final UUID SOMEBODY = UUID.randomUUID();

    /**
     * A shop without what there is to say about its item, as that takes much longer and any thread can find it out.
     *
     * @param goods a copy, for one thread
     */
    record Seen(@NotNull ItemStack goods, @NotNull Function<ItemFacts, ShopFacts> with) {
    }

    private final Function<NamespacedKey, List<String>> names;
    private final Map<NamespacedKey, List<String>> worlds = new HashMap<>();

    /** @param names gives all names of a world, the usual one first */
    ShopReader(@NotNull Function<NamespacedKey, List<String>> names) {
        this.names = names;
    }

    /** Null for a shop that is not for everybody to find. */
    @Nullable Seen read(@NotNull Place place, @NotNull Shop<?, ?> shop) {
        if (!shop.playerAuthorize(SOMEBODY, BuiltInShopPermission.SEARCH) || !shop.playerAuthorize(SOMEBODY, BuiltInShopPermission.SHOW_INFORMATION)
                || !(shop.price() instanceof Number price) || !Double.isFinite(price.doubleValue())) {
            return null;
        }
        IShopType type = shop.shopType();
        QUser owner = shop.getOwner();
        List<String> world = this.worlds.computeIfAbsent(place.world(), this.names);
        int amount = Math.max(1, shop.getShopStackingAmount());
        boolean isBuying = type.isBuying();
        boolean isFrozen = type.isTradingBlocked() || !shop.shopState().isTradingAllowed();
        boolean isUnlimited = shop.isUnlimited();
        String name = text(shop.getShopName());
        String currency = text(shop.getCurrency());
        String ownerName = owner == null ? "" : text(owner.getUsername());
        String ownerId = owner == null ? "" : text(owner.getUniqueId());
        return new Seen(shop.getItem().clone(), item -> new ShopFacts(place, world, item, amount, new BigDecimal(price.toString()), isBuying, isFrozen,
                isUnlimited, name, ownerName, ownerId, currency));
    }

    private static @NotNull String text(@Nullable Object text) {
        return text == null ? "" : text.toString().strip();
    }
}
