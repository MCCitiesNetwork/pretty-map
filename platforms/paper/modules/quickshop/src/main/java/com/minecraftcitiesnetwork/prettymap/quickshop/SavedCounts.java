package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.cache.ShopInventoryCountCache;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/**
 * Asks QuickShop's database what was in each chest when QuickShop last counted. Looking into the chests would load all their chunks.
 * Runs on the thread of the executor alone.
 */
final class SavedCounts {

    /** The database is there for QuickShop first. */
    private static final int AT_ONCE = 4;

    private final Iterator<Map.Entry<Place, Shop<?, ?>>> left;
    private final Function<Shop<?, ?>, CompletableFuture<ShopInventoryCountCache>> database;
    private final BiConsumer<Place, Count> tell;
    private final Executor worker;

    SavedCounts(@NotNull List<Map.Entry<Place, Shop<?, ?>>> shops, @NotNull Function<Shop<?, ?>, CompletableFuture<ShopInventoryCountCache>> database,
                @NotNull BiConsumer<Place, Count> tell, @NotNull Executor worker) {
        this.left = shops.iterator();
        this.database = database;
        this.tell = tell;
        this.worker = worker;
    }

    void begin() {
        for (int i = 0; i < AT_ONCE; i++) {
            askNext();
        }
    }

    private void askNext() {
        if (!this.left.hasNext()) {
            return;
        }
        Map.Entry<Place, Shop<?, ?>> next = this.left.next();
        this.database.apply(next.getValue()).whenCompleteAsync((count, problem) -> {
            // Without an answer nobody knows, and the card says nothing of it
            if (count != null && count.initialized()) {
                this.tell.accept(next.getKey(), new Count(count.getStock(), count.getSpace(), false));
            }
            askNext();
        }, this.worker);
    }
}
