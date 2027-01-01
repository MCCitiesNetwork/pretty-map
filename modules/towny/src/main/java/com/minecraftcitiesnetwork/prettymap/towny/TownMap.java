package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.Sched;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.TownyUniverse;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.Town;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.Server;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Towny's towns and nations on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>Everything is read again after a change, a little in each tick, and another thread finds out what that looks like. However
 * many changes there are, this happens at most once a second.
 */
final class TownMap implements AutoCloseable {

    /** How long to read in each tick, in nanoseconds. */
    private static final long WORK = 1_000_000;
    private static final int TICKS_IN_SECOND = 20;
    /** Towny tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;
    private static final List<String> OWN_ICONS = List.of(TownSettings.TOWN, TownSettings.CAPITAL, TownSettings.RUINED, TownSettings.OUTPOST);
    /** Where the map knows no height yet. */
    private static final double SEA = 63;

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final PrettyMapApi map;
    private final ExecutorService worker;
    private final Map<TownLayer, MarkerLayer> layers = new EnumMap<>(TownLayer.class);
    private final Map<String, String> icons;
    private final TownyNews news;
    private final ScheduledTask ticks;
    private TownSettings settings;
    private TownReader reader;
    private TownMarkers markers;
    private volatile boolean isChanged;
    private int looksToTake;
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    private int ticksSinceLook = TICKS_IN_SECOND;
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. A town or nation that goes away meanwhile is gone after the next look. */
    private final class Reading {

        private final ShownFilter filter = TownMap.this.settings.filter();
        private final TownReader reader = TownMap.this.reader;
        private final TownMarkers markers = TownMap.this.markers;
        private final Map<String, World> worlds = new HashMap<>();
        private final Iterator<Town> townsLeft = List.copyOf(TownyUniverse.getInstance().getTowns()).iterator();
        private final Iterator<Nation> nationsLeft = List.copyOf(TownyUniverse.getInstance().getNations()).iterator();
        private final Map<Town, TownFacts> towns = new HashMap<>();
        private final List<NationFacts> nations = new ArrayList<>();
        private final int blockSize = TownySettings.getTownBlockSize();

        private Reading() {
            for (World world : TownMap.this.server.getWorlds()) {
                this.worlds.put(world.getName(), world);
            }
        }

        /** Returns whether that was all. */
        private boolean readOne() {
            if (this.townsLeft.hasNext()) {
                Town town = this.townsLeft.next();
                this.towns.put(town, this.reader.town(town));
            } else if (this.nationsLeft.hasNext()) {
                this.nations.add(this.reader.nation(this.nationsLeft.next()));
            }
            return !this.townsLeft.hasNext() && !this.nationsLeft.hasNext();
        }

        /** Not on the main thread. */
        private void show() {
            List<List<String>> names = this.worlds.values().stream().map(TownMap::names).toList();
            Set<String> open = names.stream().filter(this.filter::mayShow).map(List::getFirst).collect(Collectors.toSet());
            List<TownFacts> all = this.towns.entrySet().stream()
                    .map(town -> this.reader.land(town.getKey(), town.getValue(), open)).toList();
            this.markers.of(names, all, this.nations, this.blockSize).forEach((world, layers) -> layers.forEach((layer, markers) ->
                    TownMap.this.layers.get(layer).replaceAll(this.worlds.get(world), markers)));
        }
    }

    private TownMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull TownSettings settings, @NotNull Map<String, String> icons) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        this.map = map;
        this.icons = icons;
        // First of all, as this fails with a Towny that does not fit
        this.news = new TownyNews(plugin, () -> this.isChanged = true);
        // One thread, so that older towns never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap towny").factory());
        settings.layers().forEach((layer, head) -> this.layers.put(layer, map.layer(plugin, "towny." + layer.setting(), head.name())));
        use(settings);
        this.ticks = Sched.timer(plugin, this::tick, 1, 1);
    }

    static @NotNull TownMap start(@NotNull PrettyMapPlugin plugin, @NotNull TownSettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Objects.requireNonNull(TownyUniverse.getInstance(), "Towny has not read its towns");
        Map<String, String> icons = new HashMap<>();
        for (String icon : OWN_ICONS) {
            icons.put(icon, map.addIcon(plugin, "towny-" + icon, picture(icon)));
        }
        return new TownMap(plugin, map, settings, icons);
    }

    private static byte @NotNull [] picture(@NotNull String icon) {
        try (InputStream picture = Objects.requireNonNull(TownMap.class.getResourceAsStream("/" + icon + ".png"))) {
            return picture.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the picture " + icon + ".png", ex);
        }
    }

    /** What is on the map stays there until everything was read with these. */
    void use(@NotNull TownSettings settings) {
        this.settings = settings;
        settings.layers().forEach((layer, head) -> {
            this.layers.get(layer).setName(head.name());
            this.layers.get(layer).setShownAtFirst(head.isShownAtFirst());
            this.layers.get(layer).setNamesShown(settings.areNamesShown());
        });
        this.reader = new TownReader(settings);
        this.markers = new TownMarkers(settings, this.icons, ZoneId.systemDefault(), this.plugin.settings().messages(), this::heightAt);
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
            tell("Could not read the towns of Towny. The map keeps those it has.", ex);
        }
    }

    /** Returns whether it is time to read everything. */
    private boolean begin() {
        if (this.isShowing || this.ticksSinceLook < TICKS_IN_SECOND) {
            return false;
        }
        if (this.isChanged) {
            this.isChanged = false;
            this.looksToTake = LOOKS_AFTER_CHANGE;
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
            tell("Could not show the towns of Towny. The map keeps those it has.", ex);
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
