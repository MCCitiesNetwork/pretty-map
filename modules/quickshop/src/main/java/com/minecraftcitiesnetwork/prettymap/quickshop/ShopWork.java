package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.ShopManager;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the shops on the map up to date. All are read once, a little in each tick, and after that only those of which QuickShop tells.
 * Another thread makes the markers, at most once a second. Main thread only, but for what says otherwise.
 */
final class ShopWork {

    private static final int TICKS_IN_SECOND = 20;
    /** How long a failure rests, as it may last for good. */
    static final int REST = 60 * TICKS_IN_SECOND;

    private final ShopManager shops;
    private final ShopNews news;
    private final MarkerLayer layer;
    /** For the worker only. */
    private final ItemIcons pictures;
    private final IntSupplier looks;
    private final Function<ItemStack, ItemFacts> goods;
    private final Server server;
    private final SmallSteps steps;
    private final Executor worker;
    private final Logger logger;
    /** For the worker only. */
    private final ShopBook book = new ShopBook();
    private ShopMarkers markers;
    /** Whether all markers have to be made anew. */
    private volatile boolean isLookChanged;
    /** Whether the worker has heard something of the database. */
    private volatile boolean hasSavedCounts;
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    /** Whether the map may lack something that nobody will tell of again. */
    private volatile boolean hasFailed;
    private int ticksSinceFailure;
    private int looksOfItems;
    private int ticksSinceShow = TICKS_IN_SECOND;
    private ShopReading reading;
    private String lastProblem = "";

    /**
     * @param looks  changes whenever items may look different
     * @param goods  finds out what there is to know of an item, on the worker
     * @param worker one thread
     */
    ShopWork(@NotNull ShopManager shops, @NotNull ShopNews news, @NotNull MarkerLayer layer, @NotNull ItemIcons pictures, @NotNull IntSupplier looks,
             @NotNull Function<ItemStack, ItemFacts> goods, @NotNull Server server, @NotNull SmallSteps steps, @NotNull Executor worker, @NotNull Logger logger) {
        this.shops = shops;
        this.news = news;
        this.layer = layer;
        this.pictures = pictures;
        this.looks = looks;
        this.goods = goods;
        this.server = server;
        this.steps = steps;
        this.worker = worker;
        this.logger = logger;
    }

    void use(@NotNull ShopMarkers markers) {
        this.markers = markers;
        changeLook();
    }

    /** Any thread. */
    void changeLook() {
        this.isLookChanged = true;
    }

    void tick() {
        this.ticksSinceShow++;
        if (this.hasFailed && ++this.ticksSinceFailure >= REST) {
            this.hasFailed = false;
            this.ticksSinceFailure = 0;
            this.news.forget();
        }
        if (this.reading != null) {
            return;
        }
        try {
            if (begin()) {
                this.steps.begin(this::goOn);
            }
        } catch (RuntimeException | LinkageError ex) {
            fail(ex);
        }
    }

    /** One step of reading. Returns whether there is another. */
    private boolean goOn() {
        ShopReading now = this.reading;
        if (now == null) {
            return false;
        }
        try {
            if (!now.step()) {
                return true;
            }
            this.reading = null;
            this.ticksSinceShow = 0;
            boolean isAnew = now.isAll() || this.isLookChanged;
            this.isLookChanged = false;
            this.isShowing = true;
            ShopMarkers look = this.markers;
            Set<World> worlds = Set.copyOf(this.server.getWorlds());
            this.worker.execute(() -> show(now, look, isAnew, worlds));
        } catch (RuntimeException | LinkageError ex) {
            fail(ex);
        }
        return false;
    }

    private void fail(@NotNull Throwable problem) {
        this.reading = null;
        this.ticksSinceShow = 0;
        this.hasFailed = true;
        tell("Could not read the shops of QuickShop-Hikari. The map keeps those it has.", problem);
    }

    /** Ends what is being read. */
    void stop() {
        this.reading = null;
    }

    /** Returns whether there is anything to do. */
    private boolean begin() {
        if (this.isShowing || this.ticksSinceShow < TICKS_IN_SECOND) {
            return false;
        }
        int now = this.looks.getAsInt();
        if (now != this.looksOfItems) {
            this.looksOfItems = now;
            changeLook();
        }
        ShopReader reader = new ShopReader(key -> List.of(Objects.requireNonNull(this.server.getWorld(key)).getName(), key.asString()));
        if (this.news.takeAll()) {
            this.reading = ShopReading.ofAll(this.shops, reader, this.news, this::tell);
        } else if (this.news.hasChanged() || this.news.hasCounts() || this.isLookChanged || this.hasSavedCounts) {
            this.reading = ShopReading.ofChanged(reader, this.news, this::tell);
        }
        return this.reading != null;
    }

    /** On the worker. @param isAnew whether all markers have to be made anew */
    private void show(@NotNull ShopReading done, @NotNull ShopMarkers now, boolean isAnew, @NotNull Set<World> worlds) {
        try {
            this.hasSavedCounts = false;
            Map<Place, Optional<ShopFacts>> facts = done.facts(this.goods);
            if (done.isAll()) {
                this.book.replaceAll(facts);
            } else {
                facts.forEach((place, shop) -> this.book.change(place, shop.orElse(null)));
            }
            this.news.takeCounts().forEach(this.book::count);
            if (!isAnew) {
                Map<Place, Optional<Marker>> different = this.book.takeChanges(now::of);
                if (this.pictures.isBehind() && this.pictures.draw()) {
                    // Those that wore a dot until now
                    putAll(this.book.takeAll(now::of), worlds);
                } else {
                    different.forEach((place, marker) -> marker.ifPresentOrElse(
                            one -> this.layer.put(place::world, place.id(), one), () -> this.layer.remove(place::world, place.id())));
                }
            } else {
                this.pictures.begin();
                Map<Place, Marker> all = this.book.takeAll(now::of);
                putAll(this.pictures.draw() ? this.book.takeAll(now::of) : all, worlds);
            }
            if (done.isAll()) {
                askDatabase(done);
                forgetProblem();
            }
        } catch (RuntimeException | LinkageError ex) {
            this.hasFailed = true;
            tell("Could not show the shops of QuickShop-Hikari. The map keeps those it has.", ex);
        } finally {
            this.isShowing = false;
        }
    }

    private void putAll(@NotNull Map<Place, Marker> markers, @NotNull Set<World> worlds) {
        Map<NamespacedKey, Map<String, Marker>> each = new HashMap<>();
        markers.forEach((place, marker) -> each.computeIfAbsent(place.world(), key -> new HashMap<>()).put(place.id(), marker));
        worlds.forEach(world -> this.layer.replaceAll(world, each.getOrDefault(world.getKey(), Map.of())));
    }

    private void askDatabase(@NotNull ShopReading done) {
        List<Map.Entry<Place, Shop<?, ?>>> unknown = done.shops().entrySet().stream().filter(shop -> this.book.lacksCount(shop.getKey())).toList();
        new SavedCounts(unknown, this.shops::queryShopInventoryCacheInDatabase, (place, count) -> {
            this.book.countBefore(place, count);
            this.hasSavedCounts = true;
        }, this.worker).begin();
    }

    /** Any thread. Says the same only once, also when it is the same with thousands of shops. */
    private synchronized void tell(@NotNull String what, @NotNull Throwable problem) {
        if (!problem.toString().equals(this.lastProblem)) {
            this.lastProblem = problem.toString();
            this.logger.log(Level.WARNING, what, problem);
        }
    }

    private synchronized void forgetProblem() {
        this.lastProblem = "";
    }
}
