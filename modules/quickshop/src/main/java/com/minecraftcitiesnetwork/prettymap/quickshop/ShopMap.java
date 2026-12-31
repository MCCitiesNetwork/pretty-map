package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.QuickShopAPI;
import com.ghostchu.quickshop.api.shop.Shop;
import com.ghostchu.quickshop.api.shop.ShopManager;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.marker.ItemHeads;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The shops on the map, from {@link #start} until {@link #close}. Main thread only, but for what says otherwise.
 *
 * <p>All shops are read once, a little in each tick, and after that only those of which QuickShop tells. Another thread makes the markers,
 * at most once a second.
 */
final class ShopMap implements AutoCloseable {

    /** How long to read in each tick, in nanoseconds. */
    private static final long WORK = 1_000_000;
    private static final int TICKS_IN_SECOND = 20;

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final ShopManager shops;
    private final MarkerLayer layer;
    private final ShopNews news;
    /** Any thread. */
    private volatile Set<Place> read = ConcurrentHashMap.newKeySet();
    private final ExecutorService worker;
    /** For the worker only. */
    private final ShopBook book = new ShopBook();
    /** For the worker only. */
    private final ItemIcons pictures;
    private final ItemHeads heads;
    private final BukkitTask ticks;
    private ShopMarkers markers;
    /** Whether all markers have to be made anew. */
    private volatile boolean isLookChanged;
    /** Whether the worker has heard something of the database. */
    private volatile boolean hasSavedCounts;
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    private int looksOfItems;
    private int ticksSinceShow = TICKS_IN_SECOND;
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. A shop that changes or goes meanwhile is in the news, and is read again after this. */
    private final class Reading {

        private final boolean isAll;
        private final ShopReader reader = new ShopReader(key ->
                List.of(Objects.requireNonNull(ShopMap.this.server.getWorld(key)).getName(), key.asString()));
        private final Iterator<Shop<?, ?>> allLeft;
        private final Iterator<Map.Entry<Place, Optional<Shop<?, ?>>>> changedLeft;
        private final Map<Place, Shop<?, ?>> shops = new HashMap<>();
        /** Empty for those that are gone, or that nobody is to see. */
        private final Map<Place, Optional<ShopReader.Seen>> seen = new HashMap<>();

        private Reading(boolean isAll, @NotNull List<Shop<?, ?>> all, @NotNull Map<Place, Optional<Shop<?, ?>>> changed) {
            this.isAll = isAll;
            this.allLeft = all.iterator();
            this.changedLeft = changed.entrySet().iterator();
        }

        /** Returns whether that was all. */
        private boolean readOne() {
            if (this.allLeft.hasNext()) {
                Shop<?, ?> shop = this.allLeft.next();
                Place place = Place.of(shop.bukkitLocation());
                if (place != null) {
                    read(place, shop);
                }
            } else if (this.changedLeft.hasNext()) {
                Map.Entry<Place, Optional<Shop<?, ?>>> next = this.changedLeft.next();
                next.getValue().ifPresentOrElse(shop -> read(next.getKey(), shop), () -> {
                    ShopMap.this.read.remove(next.getKey());
                    this.seen.put(next.getKey(), Optional.empty());
                });
            }
            return !this.allLeft.hasNext() && !this.changedLeft.hasNext();
        }

        private void read(@NotNull Place place, @NotNull Shop<?, ?> shop) {
            ShopMap.this.read.add(place);
            this.shops.put(place, shop);
            try {
                this.seen.put(place, Optional.ofNullable(this.reader.read(place, shop)));
            } catch (RuntimeException ex) {
                leaveOut(place, ex);
                this.seen.put(place, Optional.empty());
            }
        }

        /** One shop that makes trouble must not hide all others. */
        private void leaveOut(@NotNull Place place, @NotNull RuntimeException problem) {
            tell("Could not read the shop at " + place.id() + " in " + place.world() + ". The map leaves it out.", problem);
        }

        /** For the worker. */
        private void write() {
            // Many shops trade the same
            Map<ItemStack, ItemFacts> known = new HashMap<>();
            Map<Place, Optional<ShopFacts>> facts = new HashMap<>();
            this.seen.forEach((place, shop) -> {
                try {
                    facts.put(place, shop.map(one -> one.with().apply(known.computeIfAbsent(one.goods(), Goods::read))));
                } catch (RuntimeException ex) {
                    leaveOut(place, ex);
                    facts.put(place, Optional.empty());
                }
            });
            if (this.isAll) {
                ShopMap.this.book.replaceAll(facts);
            } else {
                facts.forEach((place, shop) -> ShopMap.this.book.change(place, shop.orElse(null)));
            }
        }
    }

    private ShopMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull ShopManager shops, @NotNull ShopSettings settings, @NotNull Path heads) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        this.shops = shops;
        this.news = new ShopNews(place -> this.read.contains(place), shop -> Place.of(shop.bukkitLocation()));
        // First of all, as this fails with a QuickShop that does not fit
        this.server.getPluginManager().registerEvents(this.news, plugin);
        this.heads = new ItemHeads(heads, () -> plugin.settings().server().skinWebsites(), () -> this.isLookChanged = true, this.logger);
        this.pictures = new ItemIcons("quickshop-item-", plugin, this.heads::get, (name, png) -> map.addIcon(plugin, name, png), this.logger);
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap quickshop").factory());
        this.layer = map.layer(plugin, "quickshop.shops", "Shops");
        // Thousands of them would cover the city for everybody who is not looking for one. The search finds them anyway
        this.layer.setShownAtFirst(false);
        use(settings);
        this.ticks = this.server.getScheduler().runTaskTimer(plugin, this::tick, 0, 1);
    }

    static @NotNull ShopMap start(@NotNull PrettyMapPlugin plugin, @NotNull ShopSettings settings, @NotNull Path heads) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Plugin running = Objects.requireNonNull(plugin.getServer().getPluginManager().getPlugin("QuickShop-Hikari"));
        if (running.getClass().getClassLoader() != QuickShopAPI.class.getClassLoader()) {
            // Somebody loaded it anew, and the one from before would show shops that never change again
            throw new IllegalStateException("PrettyMap still knows the QuickShop-Hikari from before");
        }
        return new ShopMap(plugin, map, Objects.requireNonNull(QuickShopAPI.getInstance().getShopManager()), settings, heads);
    }

    void use(@NotNull ShopSettings settings) {
        this.markers = new ShopMarkers(settings, this.plugin.settings().messages(), this.pictures::of);
        this.isLookChanged = true;
    }

    private void tick() {
        this.ticksSinceShow++;
        long end = System.nanoTime() + WORK;
        try {
            if (this.reading == null && !begin()) {
                return;
            }
            while (!this.reading.readOne()) {
                if (System.nanoTime() >= end) {
                    return;
                }
            }
            Reading done = this.reading;
            this.reading = null;
            this.ticksSinceShow = 0;
            boolean isAnew = done.isAll || this.isLookChanged;
            this.isLookChanged = false;
            this.isShowing = true;
            ShopMarkers now = this.markers;
            Set<World> worlds = Set.copyOf(this.server.getWorlds());
            this.worker.execute(() -> show(done, now, isAnew, worlds));
        } catch (RuntimeException | LinkageError ex) {
            this.reading = null;
            this.ticksSinceShow = 0;
            this.news.forget();
            tell("Could not read the shops of QuickShop-Hikari. The map keeps those it has.", ex);
        }
    }

    /** Returns whether there is anything to do. */
    private boolean begin() {
        if (this.isShowing || this.ticksSinceShow < TICKS_IN_SECOND) {
            return false;
        }
        int looks = this.plugin.looksOfItems();
        if (looks != this.looksOfItems) {
            this.looksOfItems = looks;
            this.isLookChanged = true;
        }
        if (this.news.takeAll()) {
            this.read = ConcurrentHashMap.newKeySet();
            this.reading = new Reading(true, this.shops.getAllShops().stream().<Shop<?, ?>>map(shop -> shop).toList(), Map.of());
            return true;
        }
        Map<Place, Optional<Shop<?, ?>>> changed = this.news.takeChanged();
        if (changed.isEmpty() && !this.isLookChanged && !this.hasSavedCounts && !this.news.hasCounts()) {
            return false;
        }
        this.reading = new Reading(false, List.of(), changed);
        return true;
    }

    /** On the worker. @param isAnew whether all markers have to be made anew */
    private void show(@NotNull Reading done, @NotNull ShopMarkers now, boolean isAnew, @NotNull Set<World> worlds) {
        try {
            this.hasSavedCounts = false;
            done.write();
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
                Map<Place, Marker> markers = this.book.takeAll(now::of);
                putAll(this.pictures.draw() ? this.book.takeAll(now::of) : markers, worlds);
            }
            if (done.isAll) {
                askDatabase(done);
            }
            tell("", null);
        } catch (RuntimeException | LinkageError ex) {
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

    private void askDatabase(@NotNull Reading done) {
        List<Map.Entry<Place, Shop<?, ?>>> unknown = done.shops.entrySet().stream().filter(shop -> this.book.lacksCount(shop.getKey())).toList();
        new SavedCounts(unknown, this.shops::queryShopInventoryCacheInDatabase, (place, count) -> {
            this.book.countBefore(place, count);
            this.hasSavedCounts = true;
        }, this.worker).begin();
    }

    /** Says the same only once, also when it is the same with thousands of shops. */
    private synchronized void tell(@NotNull String what, @Nullable Throwable problem) {
        String now = problem == null ? "" : problem.toString();
        if (problem != null && !now.equals(this.lastProblem)) {
            this.logger.log(Level.WARNING, what, problem);
        }
        this.lastProblem = now;
    }

    @Override
    public void close() {
        this.ticks.cancel();
        HandlerList.unregisterAll(this.news);
        this.worker.shutdownNow();
        this.heads.close();
        this.layer.delete();
    }
}
