package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.event.Phase;
import com.ghostchu.quickshop.api.event.management.ShopCreateEvent;
import com.ghostchu.quickshop.api.event.management.ShopDeleteEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopPriceEvent;
import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.ShopChunk;
import com.ghostchu.quickshop.api.shop.ShopManager;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;

/** All of the module but what needs a server, with a QuickShop that changes and fails when a test wants it to. */
class ShopWorkTest {

    /** Enough for several rounds. */
    private static final int A_WHILE = 200;

    /** What QuickShop knows, in its own maps. */
    private final Map<String, Map<ShopChunk, Map<Location, Shop<?, ?>>>> all = new LinkedHashMap<>();
    private final Map<Location, Shop<?, ?>> west = chunk();
    private final Map<Location, Shop<?, ?>> east = chunk();
    private final Map<Integer, Map<String, Object>> answers = new TreeMap<>();
    /** What happens when a shop is read. */
    private final Map<Integer, Runnable> meanwhile = new TreeMap<>();
    private final Map<String, String> shown = new TreeMap<>();
    private final List<String> warnings = new ArrayList<>();
    private int readings;
    private Error problemOfQuickShop;
    private RuntimeException problemOfMap;

    private final ShopNews news = new ShopNews(shop -> Place.of(shop.bukkitLocation()));
    private ShopWork work;

    @BeforeEach
    void begin() throws ReflectiveOperationException {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                ShopWorkTest.this.warnings.add(line.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        ItemIcons pictures = new ItemIcons("test-", new ItemIcons.Packs() {
            @Override
            public int looksOfItems() {
                return 0;
            }

            @Override
            public int drawItems(Consumer<ItemPictures> use) {
                return -1;
            }
        }, head -> null, (name, png) -> name, logger);
        this.work = new ShopWork(quickShop(), this.news, layer(), pictures, () -> 0, item -> Shops.DIAMOND, Shops.SERVER, new SmallSteps((work, ticks) -> work.run()), Runnable::run,
                logger);
        this.work.use(new ShopMarkers(ShopSettings.read(BasicConfigurationNode.root(), Assertions::fail), Messages.english(), pictures::of));
    }

    private Map<Location, Shop<?, ?>> chunk() {
        Map<Location, Shop<?, ?>> chunk = new LinkedHashMap<>();
        this.all.computeIfAbsent("world", world -> new LinkedHashMap<>()).put(StandIn.of(ShopChunk.class, Map.of()), chunk);
        return chunk;
    }

    private ShopManager quickShop() {
        return (ShopManager) Proxy.newProxyInstance(ShopManager.class.getClassLoader(), new Class<?>[] {ShopManager.class}, (self, method, given) -> {
            if (method.getName().equals("queryShopInventoryCacheInDatabase")) {
                return CompletableFuture.completedFuture(null);
            }
            Assertions.assertEquals("getShops", method.getName());
            this.readings++;
            if (this.problemOfQuickShop != null) {
                throw this.problemOfQuickShop;
            }
            return this.all;
        });
    }

    private MarkerLayer layer() {
        return (MarkerLayer) Proxy.newProxyInstance(MarkerLayer.class.getClassLoader(), new Class<?>[] {MarkerLayer.class}, (self, method, given) -> {
            if (this.problemOfMap != null) {
                throw this.problemOfMap;
            }
            switch (method.getName()) {
                case "put" -> this.shown.put((String) given[1], ((Marker) given[2]).label());
                case "remove" -> this.shown.remove((String) given[1]);
                default -> {
                    this.shown.clear();
                    ((Map<?, ?>) given[1]).forEach((id, marker) -> this.shown.put((String) id, ((Marker) marker).label()));
                }
            }
            return null;
        });
    }

    private Shop<?, ?> put(Map<Location, Shop<?, ?>> chunk, int number) {
        Map<String, Object> told = Shops.answers();
        told.put("bukkitLocation", Shops.location(number));
        told.put("playerAuthorize", true);
        this.answers.put(number, told);
        Shop<?, ?> quiet = Shops.standIn(told);
        Shop<?, ?> shop = (Shop<?, ?>) Proxy.newProxyInstance(Shop.class.getClassLoader(), new Class<?>[] {Shop.class}, (self, method, given) -> {
            if (method.getName().equals("shopType")) {
                this.meanwhile.getOrDefault(number, () -> { }).run();
            }
            return method.invoke(quiet, given);
        });
        chunk.put(Shops.location(number), shop);
        return shop;
    }

    private void wait(int ticks) {
        for (int i = 0; i < ticks; i++) {
            this.work.tick();
        }
    }

    private static Map<String, String> diamonds(int... numbers) {
        Map<String, String> shown = new TreeMap<>();
        for (int number : numbers) {
            shown.put(Shops.place(number).id(), "Diamond $0.78");
        }
        return shown;
    }

    @Test
    void shopsThatComeAndGoWhileAllAreReadAreShownAsTheyAreAfterwards() {
        put(this.west, 1);
        Shop<?, ?> goesBeforeItsChunk = put(this.east, 2);
        put(this.east, 3);
        Shop<?, ?> goesAfterItsChunk = put(this.east, 4);
        this.meanwhile.put(1, () -> {
            this.meanwhile.clear();
            this.east.remove(Shops.location(2));
            this.news.onEvent(new ShopDeleteEvent(Phase.POST, goesBeforeItsChunk, false));
            this.news.onEvent(new ShopCreateEvent(Phase.POST, put(this.west, 5), null, null));
            this.meanwhile.put(3, () -> {
                this.east.remove(Shops.location(4));
                this.news.onEvent(new ShopDeleteEvent(Phase.POST, goesAfterItsChunk, false));
            });
        });
        wait(A_WHILE);
        Assertions.assertEquals(diamonds(1, 3, 5), this.shown);
        Assertions.assertEquals(1, this.readings);
    }

    @Test
    void whatTheMapCouldNotShowIsReadAgainAfterAMinute() {
        Shop<?, ?> shop = put(this.west, 1);
        wait(A_WHILE);
        this.problemOfMap = new IllegalStateException("Not now");
        this.answers.get(1).put("price", 32.0);
        this.news.onEvent(new ShopPriceEvent(Phase.POST, shop, 12.5, 32.0));
        wait(A_WHILE);
        this.problemOfMap = null;
        wait(ShopWork.REST - 2 * A_WHILE);
        Assertions.assertEquals(diamonds(1), this.shown);
        wait(2 * A_WHILE);
        Assertions.assertEquals(Map.of(Shops.place(1).id(), "Diamond $2"), this.shown);
        wait(2 * ShopWork.REST);
        Assertions.assertEquals(2, this.readings);
        Assertions.assertEquals(1, this.warnings.size());
    }

    /** QuickShop may be gone by then, and the map is. */
    @Test
    void afterTheEndNothingMoreIsReadOrShown() {
        for (int number = 1; number < 6; number++) {
            put(number < 3 ? this.west : this.east, number);
        }
        List<Integer> read = new ArrayList<>();
        for (int number = 1; number < 6; number++) {
            int shop = number;
            this.meanwhile.put(shop, () -> read.add(shop));
        }
        this.meanwhile.put(1, () -> {
            read.add(1);
            this.work.stop();
        });
        this.work.tick();
        Assertions.assertEquals(Set.of(1), Set.copyOf(read), "no more than the step in which it ended");
        Assertions.assertEquals(Map.of(), this.shown);
    }

    @Test
    void aFailureThatLastsIsTriedOnceAMinuteAndToldOnce() {
        put(this.west, 1);
        this.problemOfQuickShop = new NoSuchMethodError("getShops");
        wait(3 * ShopWork.REST + A_WHILE);
        Assertions.assertEquals(4, this.readings);
        Assertions.assertEquals(1, this.warnings.size());
        this.problemOfQuickShop = null;
        wait(ShopWork.REST);
        Assertions.assertEquals(diamonds(1), this.shown);
    }

    @Test
    void aShopThatDoesNotFitLeavesAllOthersOnTheMap() {
        for (int number = 1; number < 6; number++) {
            put(number < 3 ? this.west : this.east, number);
        }
        for (int number : new int[] {2, 3}) {
            this.meanwhile.put(number, () -> {
                throw new NoSuchMethodError("shopType");
            });
        }
        wait(2 * ShopWork.REST);
        Assertions.assertEquals(diamonds(1, 4, 5), this.shown);
        Assertions.assertEquals(1, this.readings);
        Assertions.assertEquals(1, this.warnings.size());
    }
}
