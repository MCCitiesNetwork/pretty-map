package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.event.Phase;
import com.ghostchu.quickshop.api.event.QSConfigurationReloadEvent;
import com.ghostchu.quickshop.api.event.inventory.ShopInventoryCalculateEvent;
import com.ghostchu.quickshop.api.event.management.ShopCreateEvent;
import com.ghostchu.quickshop.api.event.management.ShopDeleteEvent;
import com.ghostchu.quickshop.api.event.management.ShopLoadEvent;
import com.ghostchu.quickshop.api.event.management.ShopUnloadEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopItemEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopPriceEvent;
import com.ghostchu.quickshop.api.shop.Shop;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ShopNewsTest {

    private final Shop<?, ?> shop = Shops.stranger(1);
    private final Shop<?, ?> other = Shops.stranger(2);
    private final Set<Place> known = new HashSet<>();
    private final ShopNews news = new ShopNews(this.known::contains, shop -> Shops.place(Integer.parseInt(shop.toString())));

    @Test
    void onlyWhatHasHappenedCounts() {
        for (Phase phase : Phase.values()) {
            this.news.onEvent(new ShopPriceEvent(phase, this.shop, 1.0, 2.0));
            Assertions.assertEquals(phase == Phase.POST ? Map.of(Shops.place(1), Optional.of(this.shop)) : Map.of(), this.news.takeChanged(), phase.name());
        }
        // Somebody forbade it, so there is no POST
        this.news.onEvent(new ShopPriceEvent(Phase.PRE_CANCELLABLE, this.shop, 1.0, 2.0));
        this.news.onEvent(new ShopPriceEvent(Phase.MAIN, this.shop, 1.0, 2.0));
        Assertions.assertEquals(Map.of(), this.news.takeChanged());
    }

    @Test
    void theLastOfSeveralNewsAboutAPlaceCounts() {
        this.news.onEvent(new ShopCreateEvent(Phase.POST, this.shop, null, null));
        this.news.onEvent(new ShopDeleteEvent(Phase.POST, this.shop, false));
        this.news.onEvent(new ShopPriceEvent(Phase.POST, this.other, 1.0, 2.0));
        Assertions.assertEquals(Map.of(Shops.place(1), Optional.empty(), Shops.place(2), Optional.of(this.other)), this.news.takeChanged());
        this.news.onEvent(new ShopDeleteEvent(Phase.POST, this.shop, false));
        this.news.onEvent(new ShopCreateEvent(Phase.POST, this.shop, null, null));
        Assertions.assertEquals(Map.of(Shops.place(1), Optional.of(this.shop)), this.news.takeChanged());
    }

    @Test
    void manyCountsBecomeOne() {
        Assertions.assertFalse(this.news.hasCounts());
        for (int stock = 9; stock > 0; stock--) {
            this.news.onEvent(new ShopInventoryCalculateEvent(this.shop, -1, stock));
        }
        this.news.onEvent(new ShopInventoryCalculateEvent(this.shop, 7, -1));
        Assertions.assertEquals(Map.of(Shops.place(1), Shops.count(1, 7)), this.news.takeCounts());
        Assertions.assertFalse(this.news.hasCounts());
        Assertions.assertEquals(Map.of(), this.news.takeChanged(), "nobody has to read the shop for that");
    }

    @Test
    void whatWasCountedOfAnotherItemIsForgotten() {
        this.news.onEvent(new ShopInventoryCalculateEvent(this.shop, -1, 5));
        this.news.onEvent(new ShopItemEvent(Phase.POST, this.shop, null, null));
        Assertions.assertEquals(Map.of(Shops.place(1), Count.NOTHING_KNOWN), this.news.takeCounts());
        this.news.onEvent(new ShopItemEvent(Phase.POST, this.shop, null, null));
        this.news.onEvent(new ShopInventoryCalculateEvent(this.shop, -1, 3));
        Assertions.assertEquals(Map.of(Shops.place(1), new Count(3, -1, true)), this.news.takeCounts());
    }

    @Test
    void aChunkThatComesOrGoesTellsNothingNewOfShopsThatWereRead() {
        this.known.add(Shops.place(1));
        for (Shop<?, ?> one : Set.of(this.shop, this.other)) {
            this.news.onEvent(new ShopLoadEvent(Phase.PRE, one));
            this.news.onEvent(new ShopUnloadEvent(Phase.POST, one));
        }
        Assertions.assertEquals(Map.of(Shops.place(2), Optional.of(this.other)), this.news.takeChanged());
    }

    @Test
    void allShopsAreReadAtFirstAndAfterAReload() {
        Assertions.assertTrue(this.news.takeAll());
        Assertions.assertFalse(this.news.takeAll());
        this.news.onEvent(new QSConfigurationReloadEvent(null));
        Assertions.assertTrue(this.news.takeAll());
    }

    @Test
    void afterAFailureAllShopsAreReadAgain() {
        this.news.takeAll();
        this.news.forget();
        Assertions.assertTrue(this.news.takeAll());
    }

    @Test
    void aShopThatGoesWhileAllAreReadLeavesTheMapAfterwards() {
        this.news.takeAll();
        this.news.onEvent(new ShopDeleteEvent(Phase.POST, this.shop, false));
        ShopBook book = new ShopBook();
        Marker marker = Marker.point(0, 0, 0).label("Diamond").build();
        book.replaceAll(Map.of(Shops.place(1), Optional.of(Shops.selling(Shops.DIAMOND, 1, "10"))));
        Assertions.assertEquals(Map.of(Shops.place(1), marker), book.takeAll((shop, count) -> marker));
        this.news.takeChanged().forEach((place, shop) -> book.change(place, shop.isPresent() ? Shops.selling(Shops.DIAMOND, 1, "10") : null));
        Assertions.assertEquals(Map.of(Shops.place(1), Optional.empty()), book.takeChanges((shop, count) -> marker));
    }
}
