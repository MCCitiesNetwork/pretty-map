package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.api.RealtyBackend;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** Realty's plots on the map, from {@link #start} until {@link #close}. Main thread only. */
final class RealtyMap implements AutoCloseable {

    private static final long SECOND = 20;

    private final PrettyMapPlugin plugin;
    private final PrettyMapApi map;
    private final RealtyBackend realty;
    private final RegionContainer regions;
    private final ExecutorService worker;
    /** Main thread only, as the next one. */
    private final Map<Offer.Kind, MarkerLayer> layers = new EnumMap<>(Offer.Kind.class);
    private int secondsSinceAll;
    private final Runnable round;
    private final Listener changes;
    private final BukkitTask rounds;
    /** Another one for other settings. */
    private volatile Plots plots;

    private RealtyMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull RealtyBackend realty,
                      @NotNull RegionContainer regions, @NotNull RealtySettings settings) {
        this.plugin = plugin;
        this.map = map;
        this.realty = realty;
        this.regions = regions;
        // One thread, so that an older answer of the database never overwrites a newer one
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap realty").factory());
        this.round = new Round<>(plugin.getServer()::getWorlds, this.worker, worlds -> this.plots.showAll(worlds), plugin.getLogger());
        use(settings);
        this.changes = RealtyChanges.follow(plugin, this.worker, () -> this.plots);
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookAgain, 0, SECOND);
    }

    /** What is on the map stays there until all plots are read again, which begins within a second. */
    void use(@NotNull RealtySettings settings) {
        for (Offer.Kind kind : Offer.Kind.values()) {
            if (!settings.colours().containsKey(kind)) {
                MarkerLayer old = this.layers.remove(kind);
                if (old != null) {
                    old.delete();
                }
            } else if (!this.layers.containsKey(kind)) {
                MarkerLayer layer = this.map.layer(this.plugin, kind.layer(), kind.title());
                // Thousands of plots would cover the city for everybody who is not looking for one
                layer.setShownAtFirst(false);
                this.layers.put(kind, layer);
            }
        }
        this.plots = new Plots(this.realty, this.regions, Map.copyOf(this.layers), new PlotMarkers(settings, this.plugin.settings().messages()), this.plugin.getLogger());
        this.secondsSinceAll = settings.secondsBetweenAll();
    }

    /** Realty tells of nearly every change at once. This is for the few it does not tell of. */
    private void lookAgain() {
        if (++this.secondsSinceAll >= this.plots.secondsBetweenAll()) {
            this.secondsSinceAll = 0;
            this.round.run();
        }
    }

    static @NotNull RealtyMap start(@NotNull PrettyMapPlugin plugin, @NotNull RealtySettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        RealtyBackend realty = plugin.getServer().getServicesManager().load(RealtyBackend.class);
        if (realty == null) {
            throw new IllegalStateException("Realty is running, but does not share its plots with other plugins");
        }
        return new RealtyMap(plugin, map, realty, WorldGuard.getInstance().getPlatform().getRegionContainer(), settings);
    }

    @Override
    public void close() {
        this.rounds.cancel();
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layers.values().forEach(MarkerLayer::delete);
    }
}
