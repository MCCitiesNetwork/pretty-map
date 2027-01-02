package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.cache.ShopInventoryCountCache;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SavedCountsTest {

    private final Queue<Runnable> worker = new ArrayDeque<>();
    private final List<CompletableFuture<ShopInventoryCountCache>> asked = new ArrayList<>();
    private final Map<Place, Count> told = new HashMap<>();

    private void begin(int shops) {
        List<Map.Entry<Place, Shop<?, ?>>> all = IntStream.range(0, shops).<Map.Entry<Place, Shop<?, ?>>>mapToObj(i -> Map.entry(Shops.place(i), Shops.stranger(i))).toList();
        new SavedCounts(all, shop -> {
            this.asked.add(new CompletableFuture<>());
            return this.asked.getLast();
        }, this.told::put, this.worker::add).begin();
    }

    private void work() {
        while (!this.worker.isEmpty()) {
            this.worker.remove().run();
        }
    }

    private static ShopInventoryCountCache answer(int stock, boolean isKnown) {
        return StandIn.of(ShopInventoryCountCache.class, Map.of("getStock", stock, "getSpace", -1, "initialized", isKnown));
    }

    @Test
    void theDatabaseIsAskedForAFewAtOnceAndMayFail() {
        begin(6);
        Assertions.assertEquals(4, this.asked.size());
        this.asked.get(0).complete(answer(5, true));
        this.asked.get(1).complete(answer(-2, false));
        Assertions.assertEquals(Map.of(), this.told, "only the worker may touch what is known");
        work();
        Assertions.assertEquals(6, this.asked.size());
        this.asked.get(2).completeExceptionally(new IllegalStateException("closed"));
        this.asked.get(5).complete(answer(0, true));
        work();
        Assertions.assertEquals(Map.of(Shops.place(0), Shops.count(5, -1), Shops.place(5), Shops.count(0, -1)), this.told);
        Assertions.assertEquals(6, this.asked.size());
    }
}
