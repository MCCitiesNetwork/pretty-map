package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.plotsquared.core.PlotSquared;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import com.plotsquared.core.plot.world.SinglePlotArea;
import com.plotsquared.core.uuid.UUIDMapping;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PlotSquared's plots on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>Everything is read again after a change, a little in each tick, and another thread finds out what that looks like. However
 * many changes there are, this happens at most once a second.
 */
final class PlotMap implements AutoCloseable {

    /** How long to read in each tick, in nanoseconds. */
    private static final long WORK = 1_000_000;
    private static final int TICKS_IN_SECOND = 20;
    /** PlotSquared tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;
    /** Some commands wait for the names of players first. */
    private static final int LOOKS_AFTER_COMMAND = 5;
    /** Where the map knows no height yet. */
    private static final double SEA = 63;

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final PrettyMapApi map;
    private final ExecutorService worker;
    private final Map<PlotLayer, MarkerLayer> layers = new EnumMap<>(PlotLayer.class);
    /** Only the worker asks for them. */
    private final Names names;
    private final PlotNews news;
    private final BukkitTask ticks;
    private PlotSettings settings;
    private PlotReader reader;
    private PlotMarkers markers;
    private volatile boolean isChanged;
    private boolean isCommanded;
    private int looksToTake;
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    private int ticksSinceLook = TICKS_IN_SECOND;
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. A plot that goes away meanwhile is gone after the next look. */
    private final class Reading {

        private final PlotReader reader = PlotMap.this.reader;
        private final PlotMarkers markers = PlotMap.this.markers;
        private final PlotSettings settings = PlotMap.this.settings;
        private final Map<World, List<AreaFacts>> worlds = new HashMap<>();
        /** Where the map can have land. */
        private final Map<World, Rectangle> maps = new HashMap<>();
        private final Iterator<PlotArea> areasLeft = Arrays.asList(PlotSquared.get().getPlotAreaManager().getAllPlotAreas()).iterator();
        private PlotReader.Area area;
        private Iterator<Plot> plotsLeft = Collections.emptyIterator();

        private Reading() {
            PrettyMap running = PlotMap.this.plugin.map();
            for (World world : PlotMap.this.server.getWorlds()) {
                this.worlds.put(world, new ArrayList<>());
                MapWorld drawn = running == null ? null : running.world(MapWorld.idOf(world.getKey().getNamespace(), world.getKey().getKey()));
                if (drawn != null) {
                    MapArea at = drawn.area();
                    this.maps.put(world, new Rectangle(at.middleX() - at.reach(), at.middleZ() - at.reachZ(), at.middleX() + at.reach(), at.middleZ() + at.reachZ()));
                }
            }
        }

        /** Returns whether that was all. */
        private boolean readOne() {
            if (this.plotsLeft.hasNext()) {
                this.area.read(this.plotsLeft.next());
            } else if (this.areasLeft.hasNext()) {
                begin(this.areasLeft.next());
            }
            return !this.plotsLeft.hasNext() && !this.areasLeft.hasNext();
        }

        private void begin(@NotNull PlotArea next) {
            World world = PlotMap.this.server.getWorld(next.getWorldName());
            // Where each plot is a world of its own, there is nothing to show around it
            if (world == null || next instanceof SinglePlotArea || !this.settings.filter().mayShow(names(world))) {
                return;
            }
            this.area = this.reader.area(next);
            this.plotsLeft = next.getPlots().iterator();
            this.worlds.get(world).add(this.area.facts());
        }

        /** Not on the main thread. */
        private void show() {
            this.worlds.forEach((world, areas) -> {
                Rectangle land = this.maps.get(world);
                this.markers.plots(names(world), areas).forEach((layer, markers) -> PlotMap.this.layers.get(layer).replaceAll(world, markers));
                PlotMap.this.layers.get(PlotLayer.FREE).replaceAll(world, land == null ? Map.of()
                        : this.markers.free(areas, land, (name, x, z) -> PlotMap.this.map.heights(world, x, z).isPresent()));
            });
        }
    }

    private PlotMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull PlotSettings settings) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        this.map = map;
        this.names = new Names(PlotMap::nameInMemory, id -> this.server.getOfflinePlayer(id).getName());
        // First of all, as this fails with a PlotSquared that does not fit
        this.news = new PlotNews(plugin, () -> this.isChanged = true, () -> this.isCommanded = true);
        // One thread, so that older plots never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap plotsquared").factory());
        settings.layers().forEach((layer, head) -> this.layers.put(layer, map.layer(plugin, "plotsquared." + layer.setting(), head.name())));
        use(settings);
        this.ticks = this.server.getScheduler().runTaskTimer(plugin, this::tick, 0, 1);
    }

    static @NotNull PlotMap start(@NotNull PrettyMapPlugin plugin, @NotNull PlotSettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Plugin running = Objects.requireNonNull(plugin.getServer().getPluginManager().getPlugin("PlotSquared"));
        if (running.getClass().getClassLoader() != PlotSquared.class.getClassLoader()) {
            // Somebody loaded it anew, and the one from before would show plots that never change again
            throw new IllegalStateException("PrettyMap still knows the PlotSquared from before");
        }
        Objects.requireNonNull(PlotSquared.get().getPlotAreaManager(), "PlotSquared has not read its plots");
        return new PlotMap(plugin, map, settings);
    }

    /** Never waits, and never asks a website. */
    private static @Nullable String nameInMemory(@NotNull UUID player) {
        UUIDMapping known = PlotSquared.get().getImpromptuUUIDPipeline().getImmediately(player);
        return known == null ? null : known.username();
    }

    /** What is on the map stays there until everything was read with these. */
    void use(@NotNull PlotSettings settings) {
        this.settings = settings;
        settings.layers().forEach((layer, head) -> {
            this.layers.get(layer).setName(head.name());
            this.layers.get(layer).setShownAtFirst(head.isShownAtFirst());
            this.layers.get(layer).setNamesShown(true);
            this.layers.get(layer).setOrder(layer.ordinal());
        });
        this.reader = new PlotReader(settings);
        this.markers = new PlotMarkers(settings, this.names, this.plugin.settings().messages(), ZoneId.systemDefault(), this::heightAt);
        this.reading = null;
        this.isChanged = true;
    }

    private static @NotNull List<String> names(@NotNull World world) {
        return List.of(world.getName(), world.getKey().toString());
    }

    private double heightAt(@NotNull String world, int x, int z) {
        World at = this.server.getWorld(world);
        return at == null ? SEA : this.map.heights(at, x, z).map(heights -> (double) heights.roof()).orElse(SEA);
    }

    private void tick() {
        this.ticksSinceLook++;
        try {
            if (this.reading == null && !begin()) {
                return;
            }
            long end = System.nanoTime() + WORK;
            while (!this.reading.readOne()) {
                if (System.nanoTime() >= end) {
                    return;
                }
            }
            Reading all = this.reading;
            this.reading = null;
            this.isShowing = true;
            this.worker.execute(() -> show(all));
        } catch (RuntimeException | LinkageError ex) {
            this.reading = null;
            tell("Could not read the plots of PlotSquared. The map keeps those it has.", ex);
        }
    }

    /** Returns whether it is time to read everything. */
    private boolean begin() {
        if (this.isShowing || this.ticksSinceLook < TICKS_IN_SECOND) {
            return false;
        }
        if (this.isChanged) {
            this.isChanged = false;
            this.looksToTake = Math.max(this.looksToTake, LOOKS_AFTER_CHANGE);
        }
        if (this.isCommanded) {
            this.isCommanded = false;
            this.looksToTake = LOOKS_AFTER_COMMAND;
        }
        if (this.looksToTake == 0 && this.ticksSinceLook < this.settings.secondsBetweenAll() * TICKS_IN_SECOND) {
            return false;
        }
        this.looksToTake = Math.max(0, this.looksToTake - 1);
        this.ticksSinceLook = 0;
        this.reading = new Reading();
        return true;
    }

    private void show(@NotNull Reading all) {
        try {
            all.show();
            tell("", null);
        } catch (RuntimeException | LinkageError ex) {
            tell("Could not show the plots of PlotSquared. The map keeps those it has.", ex);
        } finally {
            this.isShowing = false;
        }
    }

    /** Says the same only once, not at every look. */
    private synchronized void tell(@NotNull String what, @Nullable Throwable problem) {
        String now = problem == null ? "" : what + problem;
        if (problem != null && !now.equals(this.lastProblem)) {
            this.logger.log(Level.WARNING, what, problem);
        }
        this.lastProblem = now;
    }

    @Override
    public void close() {
        this.ticks.cancel();
        this.news.close();
        this.worker.shutdownNow();
        this.layers.values().forEach(MarkerLayer::delete);
    }
}
