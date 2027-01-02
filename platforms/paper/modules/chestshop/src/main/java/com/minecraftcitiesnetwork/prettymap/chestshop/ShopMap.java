package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import io.paradaux.treasury.api.ShopQueryApi;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.api.market.ShopResult;
import io.paradaux.treasury.api.market.ShopSearchQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** The shops on the map, from {@link #start} until {@link #close}. */
final class ShopMap implements AutoCloseable {

    private static final long SECOND = 20;
    /** The search looks for a part of an item's code, and has no other way to ask for all. In SQL this fits any text. */
    private static final String ANY = "%";

    private final PrettyMapPlugin plugin;
    private final MarkerLayer layer;
    private final ShopQueryApi shops;
    private final TreasuryApi money;
    private final BukkitTask rounds;
    /** Main thread only. Every sale changes what is in stock, so all shops are read again rather than each of them many times. */
    private int secondsSinceAll;
    /** Changes on the main thread. */
    private volatile ShopMarkers markers;
    private String lastProblem = "";
    /** Guarded by this. */
    private boolean isClosed;

    private ShopMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull ShopQueryApi shops,
                    @NotNull TreasuryApi money, @NotNull ShopSettings settings) {
        this.plugin = plugin;
        this.shops = shops;
        this.money = money;
        this.layer = map.layer(plugin, "chestshop.shops", "Shops");
        // Thousands of them would cover the city for everybody who is not looking for one. The search finds them anyway
        this.layer.setShownAtFirst(false);
        use(settings);
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookAgain, 0, SECOND);
    }

    static @NotNull ShopMap start(@NotNull PrettyMapPlugin plugin, @NotNull ShopSettings settings) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        ShopQueryApi shops = plugin.getServer().getServicesManager().load(ShopQueryApi.class);
        TreasuryApi money = plugin.getServer().getServicesManager().load(TreasuryApi.class);
        if (shops == null || money == null) {
            throw new IllegalStateException("Treasury is running, but does not share its shops with other plugins");
        }
        return new ShopMap(plugin, map, shops, money, settings);
    }

    /** What is on the map stays there until the shops are read again, which begins within a second. Main thread only. */
    void use(@NotNull ShopSettings settings) {
        this.markers = new ShopMarkers(settings, this.plugin.settings().messages(), this.money::formatAmount);
        this.secondsSinceAll = settings.secondsBetweenAll();
    }

    /** Bukkit lists the worlds only on the main thread. Asking the database is not for that thread. */
    private void lookAgain() {
        ShopMarkers now = this.markers;
        if (++this.secondsSinceAll < now.settings().secondsBetweenAll()) {
            return;
        }
        this.secondsSinceAll = 0;
        List<World> worlds = List.copyOf(this.plugin.getServer().getWorlds());
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> show(worlds, now));
    }

    private void show(@NotNull List<World> worlds, @NotNull ShopMarkers now) {
        Map<World, Map<String, Marker>> all = new HashMap<>();
        List<World> open = worlds.stream().filter(world -> now.settings().filter().mayShow(names(world))).toList();
        if (open.isEmpty()) {
            put(worlds, all, now);
            return;
        }
        try {
            // Leaves out what is gone, and what its owner has hidden from /find
            for (ShopResult shop : this.shops.searchShops(ShopSearchQuery.builder().itemKey(ANY).fuzzy(true)
                    .allMatches(true).build())) {
                open.stream().filter(world -> isIn(world, shop)).findFirst().ifPresent(world -> {
                    Marker marker = now.of(names(world), shop);
                    if (marker != null) {
                        all.computeIfAbsent(world, key -> new HashMap<>())
                                .put(shop.signX() + "," + shop.signY() + "," + shop.signZ(), marker);
                    }
                });
            }
        } catch (RuntimeException | LinkageError ex) {
            say(ex);
            return;
        }
        put(worlds, all, now);
    }

    private static @NotNull List<String> names(@NotNull World world) {
        return List.of(world.getName(), world.getKey().toString());
    }

    private static boolean isIn(@NotNull World world, @NotNull ShopResult shop) {
        // Shops from before there were ids have only the name
        return shop.worldUuid() == null ? world.getName().equals(shop.world()) : world.getUID().equals(shop.worldUuid());
    }

    private synchronized void put(@NotNull List<World> worlds, @NotNull Map<World, Map<String, Marker>> all,
                                  @NotNull ShopMarkers made) {
        this.lastProblem = "";
        // Those made with settings from before come too late
        if (!this.isClosed && made == this.markers) {
            worlds.forEach(world -> this.layer.replaceAll(world, all.getOrDefault(world, Map.of())));
        }
    }

    /** Once, not every minute. */
    private synchronized void say(@NotNull Throwable problem) {
        if (!this.isClosed && !this.lastProblem.equals(problem.toString())) {
            this.lastProblem = problem.toString();
            this.plugin.getLogger().log(Level.WARNING, "Could not read the shops. The old ones stay on the map.", problem);
        }
    }

    @Override
    public synchronized void close() {
        this.isClosed = true;
        this.rounds.cancel();
        this.layer.delete();
    }
}
