package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.shops.Offer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;

class ShopBookTest {

    private static final int MANY = 10_000;

    private final ShopBook book = new ShopBook();
    private final AtomicInteger made = new AtomicInteger();
    private final ShopBook.Look look = (shop, count) -> {
        this.made.incrementAndGet();
        return shop.price().signum() == 0 ? null : Marker.point(0, 0, 0).label(shop.price() + " " + count).build();
    };

    @BeforeEach
    void twoShops() {
        this.book.replaceAll(Map.of(Shops.place(1), Optional.of(Shops.selling(Shops.DIAMOND, 1, "1")), Shops.place(2), Optional.of(Shops.buying(Shops.DIAMOND, 1, "2"))));
        Assertions.assertEquals(2, this.book.takeAll(this.look).size());
        this.made.set(0);
    }

    private Map<Place, String> changes() {
        Map<Place, String> labels = new HashMap<>();
        this.book.takeChanges(this.look).forEach((place, marker) -> labels.put(place, marker.map(Marker::label).orElse("gone")));
        return labels;
    }

    @Test
    void onlyWhatLooksDifferentGoesToTheMap() {
        Assertions.assertEquals(Map.of(), changes());
        Assertions.assertEquals(0, this.made.get());
        this.book.change(Shops.place(1), Shops.selling(Shops.DIAMOND, 1, "1"));
        Assertions.assertEquals(Map.of(), changes());
        this.book.count(Shops.place(2), Shops.count(-1, 9));
        Assertions.assertEquals(Map.of(Shops.place(2), "2 " + Shops.count(-1, 9)), changes());
        this.book.count(Shops.place(2), Shops.count(4, -1));
        Assertions.assertEquals(Map.of(Shops.place(2), "2 " + Shops.count(4, 9)), changes());
    }

    @Test
    void whatGoesAwayOrIsHiddenLeavesTheMapOnce() {
        this.book.change(Shops.place(1), null);
        this.book.change(Shops.place(2), Shops.selling(Shops.DIAMOND, 1, "0"));
        this.book.change(Shops.place(3), null);
        Assertions.assertEquals(Map.of(Shops.place(1), "gone", Shops.place(2), "gone"), changes());
        this.book.change(Shops.place(1), null);
        Assertions.assertEquals(Map.of(), changes());
    }

    @Test
    void aCountThatComesBeforeItsShopIsKept() {
        this.book.count(Shops.place(3), Shops.count(5, -1));
        Assertions.assertEquals(Map.of(), changes());
        this.book.change(Shops.place(3), Shops.selling(Shops.DIAMOND, 1, "3"));
        Assertions.assertEquals(Map.of(Shops.place(3), "3 " + Shops.count(5, -1)), changes());
    }

    @Test
    void theDatabaseOnlyFillsInWhatNobodyCountedYet() {
        Assertions.assertTrue(this.book.lacksCount(Shops.place(1)));
        Assertions.assertFalse(this.book.lacksCount(Shops.place(3)));
        this.book.count(Shops.place(1), Shops.count(5, -1));
        Assertions.assertFalse(this.book.lacksCount(Shops.place(1)));
        this.book.countBefore(Shops.place(1), Shops.count(8, 7));
        this.book.countBefore(Shops.place(2), Shops.count(-1, 6));
        Assertions.assertEquals(Map.of(Shops.place(1), "1 " + Shops.count(5, 7), Shops.place(2), "2 " + Shops.count(-1, 6)), changes());
    }

    @Test
    void afterEverythingWasReadAgainOnlyThoseThatAreLeftCount() {
        this.book.count(Shops.place(1), Shops.count(5, -1));
        this.book.count(Shops.place(2), Shops.count(-1, 5));
        this.book.replaceAll(Map.of(Shops.place(1), Optional.of(Shops.selling(Shops.DIAMOND, 1, "1"))));
        Assertions.assertEquals(List.of("1 " + Shops.count(5, -1)), this.book.takeAll(this.look).values().stream().map(Marker::label).toList());
        Assertions.assertEquals(Map.of(), changes());
    }

    @Test
    void whatIsInAShopIsStillKnownWhenItIsNoLongerHidden() {
        this.book.count(Shops.place(1), Shops.count(5, -1));
        this.book.replaceAll(Map.of(Shops.place(1), Optional.empty()));
        Assertions.assertEquals(Map.of(), this.book.takeAll(this.look));
        this.book.replaceAll(Map.of(Shops.place(1), Optional.of(Shops.selling(Shops.DIAMOND, 1, "1"))));
        Assertions.assertFalse(this.book.lacksCount(Shops.place(1)));
    }

    @Test
    void aSaleInOneOfTenThousandShopsMakesOneMarker() {
        ShopMarkers markers = new ShopMarkers(ShopSettings.read(BasicConfigurationNode.root(), Assertions::fail), Messages.english(), (icon, colour, hasCrown) -> null);
        Map<Place, Optional<ShopFacts>> all = new HashMap<>();
        for (int i = 0; i < MANY; i++) {
            all.put(Shops.place(i), Optional.of(Shops.selling(Shops.DIAMOND, 1, String.valueOf(1 + i))));
        }
        this.book.replaceAll(all);
        this.book.takeAll(markers::of);
        this.book.count(Shops.place(7), Shops.count(0, -1));
        Map<Place, Optional<Marker>> different = this.book.takeChanges((shop, count) -> {
            this.made.incrementAndGet();
            return markers.of(shop, count);
        });
        Assertions.assertEquals(1, this.made.get());
        Assertions.assertEquals(new Offer(1, null, null, null, null).importance(), different.get(Shops.place(7)).orElseThrow().importance());
    }
}
