package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ShopMarkersTest {

    private static final int GREEN = 0x2F9E44;
    private static final int BLUE = 0x1971C2;
    private static final int GREY = 0x868E96;

    private final List<String> problems = new ArrayList<>();
    private ShopMarkers markers;

    @BeforeEach
    void readTheFileOfTheModule() throws ConfigurateException {
        ShopSettings bundled = ShopSettings.read(YamlConfigurationLoader.builder().url(ShopMarkersTest.class.getResource("/config.yml")).build().load(), this.problems::add);
        use();
        Assertions.assertEquals(bundled, this.markers.settings(), "whoever has an empty file sees the same");
        Assertions.assertEquals(List.of(), this.problems);
    }

    /** @param lines what stands in the file of the module */
    private void use(String... lines) throws ConfigurateException {
        ShopSettings settings = ShopSettings.read(YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load(), this.problems::add);
        this.markers = new ShopMarkers(settings, Messages.english(),
                (icon, colour, hasCrown) -> icon.look().item().endsWith("sword") ? null : icon.look().item() + " #" + Integer.toHexString(colour));
    }

    private Marker show(ShopFacts shop, int stock, int space) {
        return this.markers.of(shop, Shops.count(stock, space));
    }

    @Test
    void theSearchFindsTheItemFirstAndThenThePriceOfOne() {
        Assertions.assertEquals("Diamond $1200", show(Shops.selling(Shops.DIAMOND, 1, "1200"), 5, -1).label());
        Assertions.assertEquals("Diamond $2.50", show(Shops.selling(Shops.DIAMOND, 16, "40"), 5, -1).label());
        Assertions.assertEquals("Diamond (buys for $2)", show(Shops.buying(Shops.DIAMOND, 1, "2"), -1, 5).label());
    }

    @Test
    void aCardTellsWhatBuyersWantToKnow() {
        Marker sells = show(Shops.named(Shops.selling(Shops.DIAMOND, 16, "40"), "Gems *and* more", ""), 12, -1);
        Assertions.assertEquals("**Buy** 16 for $40 (192 in stock)\n**A full stack** 64 for $160\n**Shop:** Gems \\*and\\* more\n**Owner:** Ann", sells.detail());
        Assertions.assertEquals("**Buy** 1 for $1,200 (3 in stock)\n**About:** Sharpness V, Unbreaking III\n**Owner:** Ann",
                show(Shops.selling(Shops.SWORD, 1, "1200"), 3, -1).detail());
        Assertions.assertEquals("**Sell** 64 for $100\n**Room for** 1728\n**Owner:** Ann", show(Shops.buying(Shops.DIAMOND, 64, "100"), -1, 27).detail());
    }

    @Test
    void whatNobodyCountedIsNotSoldOut() {
        Marker unknown = this.markers.of(Shops.selling(Shops.SWORD, 1, "5"), null);
        Assertions.assertTrue(unknown.detail().startsWith("**Buy** 1 for $5\n"), unknown.detail());
        Assertions.assertEquals(-1, unknown.importance());
        Assertions.assertEquals(unknown, show(Shops.selling(Shops.SWORD, 1, "5"), -1, 0), "it does not buy, so its room says nothing");
    }

    @Test
    void whereNobodyCanTradeComesLastAndIsGrey() {
        Marker sells = show(Shops.selling(Shops.DIAMOND, 1, "5"), 1, -1);
        Marker buys = show(Shops.buying(Shops.DIAMOND, 1, "5"), -1, 1);
        Assertions.assertEquals("minecraft:diamond #" + Integer.toHexString(GREEN), sells.icon());
        Assertions.assertEquals("minecraft:diamond #" + Integer.toHexString(BLUE), buys.icon());
        Assertions.assertTrue(sells.importance() > buys.importance());
        Marker soldOut = show(Shops.selling(Shops.DIAMOND, 1, "5"), 0, -1);
        Marker full = show(Shops.buying(Shops.DIAMOND, 1, "5"), -1, 0);
        Marker frozen = show(Shops.frozen(Shops.selling(Shops.DIAMOND, 1, "5")), 9, -1);
        Assertions.assertEquals("Diamond $5 (sold out)", soldOut.label());
        Assertions.assertEquals("Diamond (buys for $5) (full)", full.label());
        Assertions.assertTrue(soldOut.detail().contains("(sold out)") && full.detail().contains("(full)"));
        Assertions.assertTrue(frozen.detail().startsWith("Nobody can trade here right now\n"));
        for (Marker one : List.of(soldOut, full, frozen)) {
            Assertions.assertEquals("minecraft:diamond #" + Integer.toHexString(GREY), one.icon());
            Assertions.assertTrue(one.importance() < buys.importance());
        }
    }

    @Test
    void anUnlimitedShopIsThatOfTheServerAndNeverSoldOut() {
        Marker shop = show(Shops.unlimited(Shops.selling(Shops.SWORD, 1, "5")), 0, 0);
        Assertions.assertTrue(shop.detail().startsWith("**Buy** 1 for $5\n") && shop.detail().endsWith("**Owner:** Server shop"), shop.detail());
        Assertions.assertEquals(-1, shop.importance());
    }

    @Test
    void theOwnersOfTheServerChooseWhatIsShown() throws ConfigurateException {
        ShopFacts shop = Shops.selling(Shops.DIAMOND, 1, "5");
        use("{owners: false, sold-out: false, admin-shops: false}");
        Assertions.assertFalse(show(shop, 5, -1).detail().contains("Ann"));
        Assertions.assertNull(show(shop, 0, -1));
        Assertions.assertNull(show(Shops.frozen(shop), 5, -1));
        Assertions.assertNull(show(Shops.unlimited(shop), 5, -1));
        for (String entry : List.of("ann", "id-of-ann", "world:world", "world/Ann", "item:diamond", "item:minecraft:diamond")) {
            use("hide: ['" + entry + "']");
            Assertions.assertNull(show(shop, 5, -1), entry);
        }
        use("only: [server]");
        Assertions.assertNull(show(shop, 5, -1));
        Assertions.assertNotNull(show(Shops.unlimited(shop), 5, -1));
        use("hide: [ann]");
        Assertions.assertNull(show(Shops.unlimited(shop), 5, -1));
    }

    @Test
    void looksAndWordsCanBeOthers() throws ConfigurateException {
        ShopFacts shop = Shops.selling(Shops.DIAMOND, 16, "40");
        Assertions.assertEquals(GREEN, show(Shops.selling(Shops.SWORD, 1, "5"), 5, -1).colour(), "a dot until there is a picture");
        use("icons: {shops: dot, sold-out: '#010203'}", "colours: {sells: '#aabbcc'}", "size: 2", "farthest: 90", "currency: '{amount} coins'",
                "texts: {title: '{item} ab {each}', details: ['{amount} für {buyprice}, noch {stock}']}");
        Marker marker = show(shop, 40, -1);
        Assertions.assertEquals("dot", marker.icon());
        Assertions.assertEquals(0xAABBCC, marker.colour());
        Assertions.assertEquals(2, marker.size());
        Assertions.assertEquals(90, marker.farthest());
        Assertions.assertEquals("Diamond ab 2.50 coins", marker.label());
        Assertions.assertEquals("16 für 40 coins, noch 640", marker.detail());
        Assertions.assertEquals("Diamond ab 2.50 pearls", show(Shops.named(shop, "", "pearls"), 40, -1).label());
        Assertions.assertEquals(0x010203, show(shop, 0, -1).colour());
        use("icons: {shops: cart}");
        Assertions.assertEquals("cart", show(shop, 40, -1).icon());
        Assertions.assertEquals(List.of(), this.problems);
        use("texts: {title: '{price} {item}'}");
        Assertions.assertEquals("Diamond $2.50", show(shop, 40, -1).label());
        Assertions.assertEquals(1, this.problems.size(), "the search could not sort by that title");
    }
}
