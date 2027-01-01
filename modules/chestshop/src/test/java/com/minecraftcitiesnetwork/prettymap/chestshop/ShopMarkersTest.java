package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import io.paradaux.treasury.api.market.ShopResult;
import java.io.BufferedReader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ShopMarkersTest {

    private static final List<String> WORLD = List.of("world", "minecraft:overworld");
    private ShopMarkers markers;

    /** @param lines what stands in the file of the module */
    private static ShopSettings settings(String... lines) throws ConfigurateException {
        ConfigurationNode file = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return ShopSettings.read(file, problem -> Assertions.fail(problem));
    }

    private static ShopSettings file(String name) throws ConfigurateException {
        return ShopSettings.read(YamlConfigurationLoader.builder().url(ShopMarkersTest.class.getResource(name)).build().load(),
                problem -> Assertions.fail(problem));
    }

    @BeforeEach
    void readTheFileOfTheModule() throws ConfigurateException {
        use(file("/config.yml"));
        Assertions.assertEquals(this.markers.settings(), settings(), "whoever has an empty file sees the same");
    }

    private void use(ShopSettings settings) {
        this.markers = new ShopMarkers(settings, Messages.english(), new DecimalFormat("$#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT))::format);
    }

    private Marker shop(@Nullable String buy, @Nullable String sell, int batch, @Nullable Integer stock,
                                 @Nullable Integer room, @Nullable String owner) {
        return this.markers.of(WORLD, new ShopResult("world", null, 10, 64, -3, owner == null, null, null, null, null, owner,
                "DIAMOND", "Diamond", "Diamond", false, null, buy == null ? null : new BigDecimal(buy),
                sell == null ? null : new BigDecimal(sell), batch, stock, room, true, false));
    }

    @Test
    void theNameHasThePriceOfOne() {
        Assertions.assertEquals("Diamond $2.50", shop("160", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond $1200.00", shop("1200", null, 1, 5, 0, "Ann").label());
        Assertions.assertEquals("Diamond $0.01", shop("0.10", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond $0.00", shop("0", null, 64, 640, 0, "Ann").label());
        Assertions.assertEquals("Diamond (buys for $2.00)", shop(null, "2", 1, 0, 64, "Ann").label());
    }

    @Test
    void aClickTellsTheDeals() {
        Assertions.assertEquals("**Buy** 64 for $1,600.00 (640 in stock)\n**Sell** 64 for $100.00\nA\\*nn",
                shop("1600", "100", 64, 640, 640, "A*nn").detail());
        Assertions.assertEquals("**Buy** 1 for $5.00\nServer shop", shop("5", null, 1, null, null, null).detail());
    }

    @Test
    void whatCannotBeHadComesLast() {
        Marker soldOut = shop("5", null, 16, 15, 100, "Ann");
        Assertions.assertEquals("Diamond $0.31 (sold out)", soldOut.label());
        Assertions.assertTrue(soldOut.detail().contains("(sold out)"));
        Marker full = shop(null, "5", 16, 640, 3, "Ann");
        Assertions.assertTrue(full.detail().contains("(full)"));
        Marker buys = shop("5", "3", 16, 0, 640, "Ann");
        Marker good = shop("5", null, 16, 16, 0, "Ann");
        Assertions.assertTrue(good.importance() > buys.importance() && buys.importance() > soldOut.importance());
        Assertions.assertEquals(full.importance(), soldOut.importance());
        Assertions.assertNotEquals(good.colour(), soldOut.colour());
    }

    @Test
    void theOwnersOfTheServerChooseWhatIsShown() throws ConfigurateException {
        use(settings("owners: false", "sold-out: false", "admin-shops: false"));
        Assertions.assertEquals("**Buy** 1 for $5.00 (5 in stock)", shop("5", null, 1, 5, 0, "Ann").detail());
        Assertions.assertNull(shop("5", null, 16, 15, 100, "Ann"));
        Assertions.assertNull(shop("5", null, 1, null, null, null));
        for (String entry : List.of("ann", "world:world", "world/Ann", "item:Diamond")) {
            use(settings("hide: ['" + entry + "']"));
            Assertions.assertNull(shop("5", null, 1, 5, 0, "Ann"), entry);
        }
        use(settings("only: [server]"));
        Assertions.assertNull(shop("5", null, 1, 5, 0, "Ann"));
        Assertions.assertNotNull(shop("5", null, 1, null, null, null));
    }

    @Test
    void looksAndWordsCanBeOthers() throws ConfigurateException {
        Assertions.assertEquals(250, shop("5", null, 1, 5, 0, "Ann").farthest());
        use(settings("icons: {shops: cart, sold-out: '#010203'}", "size: 2", "farthest: 90", "read-again-after: 1",
                "texts: {title: '{item} ab {each}', details: ['{amount} für {buyprice}, noch {stock}']}"));
        Marker shop = shop("1600", null, 64, 640, 0, "Ann");
        Assertions.assertEquals("cart", shop.icon());
        Assertions.assertEquals(2, shop.size());
        Assertions.assertEquals(90, shop.farthest());
        Assertions.assertEquals("Diamond ab $25.00", shop.label());
        Assertions.assertEquals("64 für $1,600.00, noch 640", shop.detail());
        Assertions.assertEquals(0x010203, shop("5", null, 16, 15, 0, "Ann").colour());
        Assertions.assertEquals("Diamond", shop(null, null, 1, 0, 0, "Ann").label());
        Assertions.assertEquals(30, this.markers.settings().secondsBetweenAll());
    }

    @Test
    void aTitleThatTheSearchCannotSortIsNotTaken() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        BasicConfigurationNode file = BasicConfigurationNode.root();
        file.node("texts", "title").set("{price} {item}");
        Assertions.assertEquals("{item} {price}", ShopSettings.read(file, problems::add).text().title());
        Assertions.assertEquals(1, problems.size());
    }
}
