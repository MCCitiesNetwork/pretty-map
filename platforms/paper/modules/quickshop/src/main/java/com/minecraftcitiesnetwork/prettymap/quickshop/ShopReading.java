package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.ShopManager;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads shops in small steps, on the main thread. A shop that comes, changes or goes meanwhile is in {@link ShopNews}, and is read after
 * this.
 */
final class ShopReading {

    private final boolean isAll;
    private final ShopReader reader;
    private final ShopNews news;
    private final BiConsumer<String, Throwable> problems;
    /** One map for each chunk. They are QuickShop's own and may change between two steps. */
    private final Iterator<Map<?, ?>> chunksLeft;
    private final Queue<Shop<?, ?>> chunk = new ArrayDeque<>();
    private final Iterator<Map.Entry<Place, Optional<Shop<?, ?>>>> changedLeft;
    private final Map<Place, Shop<?, ?>> shops = new HashMap<>();
    /** Empty for those that are gone, or that nobody is to see. */
    private final Map<Place, Optional<ShopReader.Seen>> seen = new HashMap<>();

    private ShopReading(boolean isAll, @NotNull List<Map<?, ?>> chunks, @NotNull Map<Place, Optional<Shop<?, ?>>> changed,
                        @NotNull ShopReader reader, @NotNull ShopNews news, @NotNull BiConsumer<String, Throwable> problems) {
        this.isAll = isAll;
        this.chunksLeft = chunks.iterator();
        this.changedLeft = changed.entrySet().iterator();
        this.reader = reader;
        this.news = news;
        this.problems = problems;
    }

    /**
     * @param news     hears which shops were read
     * @param problems hears of each shop that cannot be read, from any thread
     */
    static @NotNull ShopReading ofAll(@NotNull ShopManager shops, @NotNull ShopReader reader, @NotNull ShopNews news,
                                      @NotNull BiConsumer<String, Throwable> problems) {
        List<Map<?, ?>> chunks = new ArrayList<>();
        for (Map<?, ? extends Map<?, ?>> world : shops.getShops().values()) {
            chunks.addAll(world.values());
        }
        return new ShopReading(true, chunks, Map.of(), reader, news, problems);
    }

    static @NotNull ShopReading ofChanged(@NotNull ShopReader reader, @NotNull ShopNews news, @NotNull BiConsumer<String, Throwable> problems) {
        return new ShopReading(false, List.of(), news.takeChanged(), reader, news, problems);
    }

    boolean isAll() {
        return this.isAll;
    }

    @NotNull Map<Place, Shop<?, ?>> shops() {
        return this.shops;
    }

    /** Reads one shop, or finds out which are in the next chunk. Returns whether that was all. */
    boolean step() {
        if (!this.chunk.isEmpty()) {
            read(null, this.chunk.remove());
        } else if (this.chunksLeft.hasNext()) {
            this.chunksLeft.next().values().forEach(shop -> this.chunk.add((Shop<?, ?>) shop));
        } else if (this.changedLeft.hasNext()) {
            Map.Entry<Place, Optional<Shop<?, ?>>> next = this.changedLeft.next();
            next.getValue().ifPresentOrElse(shop -> read(next.getKey(), shop), () -> this.seen.put(next.getKey(), Optional.empty()));
        }
        return this.chunk.isEmpty() && !this.chunksLeft.hasNext() && !this.changedLeft.hasNext();
    }

    /** @param known where the shop is, or null to ask it */
    private void read(@Nullable Place known, @NotNull Shop<?, ?> shop) {
        Place place = known;
        try {
            place = place == null ? Place.of(shop.bukkitLocation()) : place;
            if (place != null) {
                this.news.know(place);
                this.shops.put(place, shop);
                this.seen.put(place, Optional.ofNullable(this.reader.read(place, shop)));
            }
        } catch (RuntimeException | LinkageError ex) {
            tell(place, ex);
            if (place != null) {
                this.seen.put(place, Optional.empty());
            }
        }
    }

    /** One shop that makes trouble must not hide all others. */
    private void tell(@Nullable Place place, @NotNull Throwable problem) {
        this.problems.accept("Could not read the shop at " + (place == null ? "an unknown place" : place.id() + " in " + place.world())
                + ". The map leaves it out.", problem);
    }

    /**
     * What there is to know of each shop. Any thread, once everything is read. Empty for those that are gone, or that nobody is to see.
     *
     * @param goods finds out what there is to know of an item
     */
    @NotNull Map<Place, Optional<ShopFacts>> facts(@NotNull Function<ItemStack, ItemFacts> goods) {
        // Many shops trade the same
        Map<ItemStack, ItemFacts> known = new HashMap<>();
        Map<Place, Optional<ShopFacts>> facts = new HashMap<>();
        this.seen.forEach((place, shop) -> {
            try {
                facts.put(place, shop.map(one -> one.with().apply(known.computeIfAbsent(one.goods(), goods))));
            } catch (RuntimeException | LinkageError ex) {
                tell(place, ex);
                facts.put(place, Optional.empty());
            }
        });
        return facts;
    }
}
