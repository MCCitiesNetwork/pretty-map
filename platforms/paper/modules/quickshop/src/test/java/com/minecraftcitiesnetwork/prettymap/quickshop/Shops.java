package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.obj.QUser;
import com.ghostchu.quickshop.api.shop.IShopType;
import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.state.ShopState;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

/** Made-up shops. */
final class Shops {

    static final NamespacedKey WORLD = NamespacedKey.minecraft("overworld");
    static final UUID ANN = new UUID(1, 1);
    static final ItemFacts DIAMOND = item("Diamond", "", 64);
    static final ItemFacts SWORD = item("Diamond Sword", "Sharpness V, Unbreaking III", 1);

    private static final World OVERWORLD = StandIn.of(World.class, Map.of("getKey", WORLD, "getName", "world", "getUID", new UUID(1, 1)));
    static final Server SERVER;

    static {
        // QuickShop's classes ask the server for the plugin, and its events which thread they are on
        Plugin plugin = StandIn.of(Plugin.class, Map.of("getName", "QuickShop-Hikari", "namespace", "quickshop-hikari"));
        ServicesManager services = StandIn.of(ServicesManager.class, Map.of("getRegistration",
                new RegisteredServiceProvider<>(Object.class, new Object(), ServicePriority.Normal, plugin)));
        SERVER = StandIn.of(Server.class, Map.of("isPrimaryThread", true, "getServicesManager", services, "getWorld", OVERWORLD, "getWorlds", List.of(OVERWORLD)));
        try {
            Field server = Bukkit.class.getDeclaredField("server");
            server.setAccessible(true);
            server.set(null, SERVER);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Needs no server, and all of them are the same. */
    static final class Goods extends ItemStack {

        @Override
        public ItemStack clone() {
            return this;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Goods;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }

    private Shops() {
    }

    /** One that fails when it is asked for anything else. */
    static Shop<?, ?> standIn(Map<String, Object> answers) {
        return StandIn.of(Shop.class, answers);
    }

    static ItemFacts item(String name, String about, int stack) {
        String key = name.toLowerCase(Locale.ROOT).replace(' ', '_');
        return new ItemFacts(name, about, stack, List.of(key, "minecraft:" + key, name), new ItemIcon(new ItemLook("minecraft:" + key, "gui", 0, -1), ""));
    }

    static Place place(int number) {
        return new Place(WORLD, number, 64, 0);
    }

    static Location location(int number) {
        return new Location(OVERWORLD, number, 64, 0);
    }

    /** What a shop answers that sells 16 for 12.50. */
    static Map<String, Object> answers() {
        Map<String, Object> answers = new HashMap<>(Map.of("price", 12.5, "getShopStackingAmount", 16, "isUnlimited", false, "getShopName", "Gems",
                "getOwner", StandIn.of(QUser.class, Map.of("getUsername", "Ann", "getUniqueId", ANN)),
                "shopType", StandIn.of(IShopType.class, Map.of("isBuying", false, "isTradingBlocked", false)),
                "shopState", StandIn.of(ShopState.class, Map.of("isTradingAllowed", true)), "getItem", new Goods()));
        answers.put("getCurrency", null);
        return answers;
    }

    static ShopFacts selling(ItemFacts item, int amount, String price) {
        return new ShopFacts(place(1), List.of("world", "minecraft:overworld"), item, amount, new BigDecimal(price), false, false, false, "", "Ann", "id-of-ann", "");
    }

    static ShopFacts buying(ItemFacts item, int amount, String price) {
        ShopFacts shop = selling(item, amount, price);
        return new ShopFacts(shop.place(), shop.world(), item, amount, shop.price(), true, false, false, "", "Ann", "id-of-ann", "");
    }

    static ShopFacts frozen(ShopFacts shop) {
        return new ShopFacts(shop.place(), shop.world(), shop.item(), shop.amount(), shop.price(), shop.isBuying(), true, false, shop.name(), shop.owner(), shop.ownerId(), shop.currency());
    }

    static ShopFacts unlimited(ShopFacts shop) {
        return new ShopFacts(shop.place(), shop.world(), shop.item(), shop.amount(), shop.price(), shop.isBuying(), false, true, shop.name(), shop.owner(), shop.ownerId(), shop.currency());
    }

    static ShopFacts named(ShopFacts shop, String name, String currency) {
        return new ShopFacts(shop.place(), shop.world(), shop.item(), shop.amount(), shop.price(), shop.isBuying(), false, false, name, shop.owner(), shop.ownerId(), currency);
    }

    static Count count(int stock, int space) {
        return new Count(stock, space, false);
    }

    static Shop<?, ?> stranger(int number) {
        return standIn(Map.of("toString", number));
    }
}
