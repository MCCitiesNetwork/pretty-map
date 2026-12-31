package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.obj.QUser;
import com.ghostchu.quickshop.api.shop.IShopType;
import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.permission.BuiltInShopPermission;
import com.ghostchu.quickshop.api.shop.state.ShopState;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What is read of a shop, with stand-ins that fail when they are asked for more, such as for the chest. */
class ShopReaderTest {

    private static final UUID ANN = new UUID(1, 1);

    private static final class Goods extends ItemStack {

        @Override
        public ItemStack clone() {
            return this;
        }
    }

    private final Map<String, Object> shop = new HashMap<>();
    private final ShopReader reader = new ShopReader(world -> List.of("world", world.asString()));
    private Set<BuiltInShopPermission> everybody = Set.of(BuiltInShopPermission.SEARCH, BuiltInShopPermission.SHOW_INFORMATION);

    @BeforeEach
    void sell() {
        this.shop.putAll(Map.of("price", 12.5, "getShopStackingAmount", 16, "isUnlimited", false, "getShopName", "Gems",
                "getOwner", StandIn.of(QUser.class, Map.of("getUsername", "Ann", "getUniqueId", ANN)),
                "shopType", StandIn.of(IShopType.class, Map.of("isBuying", false, "isTradingBlocked", false)),
                "shopState", StandIn.of(ShopState.class, Map.of("isTradingAllowed", true))));
        this.shop.put("getItem", new Goods());
        this.shop.put("getCurrency", null);
    }

    private ShopFacts read() {
        Shop<?, ?> answers = Shops.standIn(this.shop);
        ShopReader.Seen seen = this.reader.read(Shops.place(1), (Shop<?, ?>) Proxy.newProxyInstance(Shop.class.getClassLoader(), new Class<?>[] {Shop.class}, (self, method, given) -> {
            if (method.getName().equals("playerAuthorize")) {
                Assertions.assertNotEquals(ANN, given[0]);
                return this.everybody.contains(given[1]);
            }
            return method.invoke(answers, given);
        }));
        return seen == null ? null : seen.with().apply(Shops.DIAMOND);
    }

    @Test
    void aShopTellsWhatItTrades() {
        Assertions.assertEquals(new ShopFacts(Shops.place(1), List.of("world", "minecraft:overworld"), Shops.DIAMOND, 16, new BigDecimal("12.5"), false, false,
                false, "Gems", "Ann", ANN.toString(), ""), read());
    }

    @Test
    void whatTheSearchOfQuickShopHidesIsNotOnTheMap() {
        this.everybody = Set.of(BuiltInShopPermission.SHOW_INFORMATION);
        Assertions.assertNull(read());
        this.everybody = Set.of(BuiltInShopPermission.SEARCH);
        Assertions.assertNull(read());
    }

    @Test
    void aStateOrATypeCanFreezeAShop() {
        this.shop.put("shopState", StandIn.of(ShopState.class, Map.of("isTradingAllowed", false)));
        Assertions.assertTrue(read().isFrozen());
        sell();
        this.shop.put("shopType", StandIn.of(IShopType.class, Map.of("isBuying", true, "isTradingBlocked", true)));
        Assertions.assertTrue(read().isFrozen());
    }

    @Test
    void aPriceThatIsNoneAndAnOwnerThatNobodyKnowsDoNoHarm() {
        this.shop.put("getOwner", null);
        Assertions.assertEquals("", read().owner());
        this.shop.put("price", Double.NaN);
        Assertions.assertNull(read());
    }
}
