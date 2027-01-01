package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.marker.ItemHeads;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.steps.EachOnce;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.ConcurrentModificationException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import me.angeschossen.lands.api.LandsIntegration;
import me.angeschossen.lands.api.land.Land;
import me.angeschossen.lands.api.nation.Nation;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The lands and nations of Lands on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>Everything is read again after a change, a little in each tick, and another thread finds out what that looks like. However
 * many changes there are, this happens at most once a second.
 */
final class LandMap implements AutoCloseable {

    /** Lands works on other threads as well. When it changes something that is being read, the next look comes soon enough. */
    private static final int LOOKS_THAT_MAY_FAIL = 5;
    /** Where the map knows no height yet. */
    private static final double SEA = 63;

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final PrettyMapApi map;
    private final LandsIntegration lands;
    private final NewerLands newer;
    private final ExecutorService worker;
    private final Map<LandLayer, MarkerLayer> layers = new EnumMap<>(LandLayer.class);
    private final Map<String, String> icons;
    private final Looks looks = new Looks();
    /** For the worker only. */
    private final MarkerGroups<Object> shown = new MarkerGroups<>();
    /** For the worker only. */
    private final Held held = new Held();
    /** For the worker only. */
    private final ItemIcons pictures;
    private final ItemHeads heads;
    private final LandsNews news;
    private final BukkitTask ticks;
    private volatile LandSettings settings;
    private LandReader reader;
    private LandMarkers markers;
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    private Reading reading;
    /** Whether what is being read may show, also when it changes what pages know. */
    private boolean isReadingShown;
    private int failedLooks;
    /** Whether Lands has changed its lands while somebody went through them. Nobody promises that this works. */
    private boolean hasToCopy;
    private String lastProblem = "";

    /** What is being read. A land or nation that goes away meanwhile is gone after the next look. */
    private final class Reading implements SmallSteps.Work {

        private final boolean isShown = LandMap.this.isReadingShown;
        private final LandReader reader = LandMap.this.reader;
        private final LandMarkers markers = LandMap.this.markers;
        private final List<Where> worlds = LandMap.this.server.getWorlds().stream().map(world -> new Where(world.getKey(), world.getName())).toList();
        private final Set<String> open = this.worlds.stream().filter(world -> LandMap.this.settings.filter().mayShow(world.names())).map(Where::name)
                .collect(Collectors.toSet());
        private final EachOnce<Land> landsLeft = each(LandMap.this.lands::getLands);
        private final EachOnce<Nation> nationsLeft = each(LandMap.this.lands::getNations);
        private final List<Supplier<LandFacts>> lands = new ArrayList<>();
        private final List<Supplier<NationFacts>> nations = new ArrayList<>();

        @Override
        public boolean goOn() {
            if (LandMap.this.reading != this) {
                return false;
            }
            try {
                if (readOne()) {
                    return true;
                }
                LandMap.this.reading = null;
                LandMap.this.failedLooks = 0;
                LandMap.this.isShowing = true;
                LandMap.this.worker.execute(() -> LandMap.this.show(this));
            } catch (ConcurrentModificationException ex) {
                LandMap.this.hasToCopy = true;
                dropReading();
                LandMap.this.looks.change();
                if (++LandMap.this.failedLooks >= LOOKS_THAT_MAY_FAIL) {
                    tell("Lands changes its lands whenever they are read. The map keeps those it has.", ex);
                }
            } catch (RuntimeException | LinkageError ex) {
                dropReading();
                tell("Could not read the lands of Lands. The map keeps those it has.", ex);
            }
            return false;
        }

        /** Returns whether there was something to read. */
        private boolean readOne() {
            if (this.reader.readChunks()) {
                return true;
            }
            Land land = this.landsLeft.next();
            if (land != null) {
                if (land.exists()) {
                    this.lands.add(this.reader.land(land, this.open));
                }
                return true;
            }
            Nation nation = this.nationsLeft.next();
            if (nation != null) {
                if (nation.exists()) {
                    this.nations.add(this.reader.nation(nation));
                }
                return true;
            }
            return false;
        }

        /** Not on the main thread. */
        private void show() {
            Found now = new Found(this.lands.stream().map(Supplier::get).toList(), this.nations.stream().map(Supplier::get).toList());
            Found found = LandMap.this.held.next(now, this.isShown);
            if (found == null && LandMap.this.pictures.isBehind()) {
                // Icons that have come meanwhile tell nothing new
                found = LandMap.this.held.shown();
            }
            if (found == null) {
                return;
            }
            LandMap.this.pictures.begin();
            this.markers.show(LandMap.this.shown, LandMap.this.layers, this.worlds, found.lands(), found.nations());
            LandMap.this.held.hasShown(found);
        }
    }

    /** Draws all new icons of one look together. */
    private record Pictures(@NotNull ItemIcons icons) implements LandMarkers.Pictures {

        @Override
        public @Nullable String of(@NotNull ItemIcon icon, int colour, boolean hasCrown) {
            return this.icons.of(icon, colour, hasCrown);
        }

        @Override
        public void drawAsked() {
            this.icons.draw();
        }
    }

    private LandMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull LandsIntegration lands, @NotNull NewerLands newer,
                    @NotNull LandSettings settings, @NotNull Map<String, String> icons, @NotNull Path folder) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        this.map = map;
        this.lands = lands;
        this.newer = newer;
        this.icons = icons;
        this.heads = new ItemHeads(folder, () -> this.settings.skinWebsites(), this.looks::change, this.logger);
        this.pictures = new ItemIcons("lands-item-", plugin, this.heads::get, (name, png) -> map.addIcon(plugin, name, png), this.logger);
        // One thread, so that older lands never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap lands").factory());
        settings.layers().forEach((layer, head) -> this.layers.put(layer, map.layer(plugin, "lands." + layer.setting(), head.name())));
        use(settings);
        this.news = new LandsNews(plugin, this.looks::change);
        // Lands may still be reading its lands. Whether it says so when it has done that already is not known
        lands.onLoad(this.looks::showAtOnce);
        this.ticks = this.server.getScheduler().runTaskTimer(plugin, this::tick, 0, 1);
    }

    static @NotNull LandMap start(@NotNull PrettyMapPlugin plugin, @NotNull LandSettings settings, @NotNull Path folder) {
        // All that may fail with a Lands that does not fit comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        LandsIntegration lands = LandsIntegration.of(plugin);
        NewerLands newer = NewerLands.find();
        LandsNews.CHANGES.size();
        Map<String, String> icons = new HashMap<>();
        for (String icon : LandSettings.OWN_ICONS) {
            icons.put(icon, map.addIcon(plugin, "lands-" + icon, picture(icon)));
        }
        return new LandMap(plugin, map, lands, newer, settings, icons, folder);
    }

    private static byte @NotNull [] picture(@NotNull String icon) {
        try (InputStream picture = Objects.requireNonNull(LandMap.class.getResourceAsStream("/" + icon + ".png"))) {
            return picture.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the picture " + icon + ".png", ex);
        }
    }

    /** What is on the map stays there until everything was read with these. */
    void use(@NotNull LandSettings settings) {
        this.settings = settings;
        settings.layers().forEach((layer, head) -> {
            this.layers.get(layer).setName(head.name());
            this.layers.get(layer).setShownAtFirst(head.isShownAtFirst());
            this.layers.get(layer).setNamesShown(settings.areNamesShown());
        });
        this.reader = new LandReader(settings, this.newer, this.lands::getUnloadedArea);
        this.markers = new LandMarkers(settings, this.icons, new Pictures(this.pictures), ZoneId.systemDefault(), this.plugin.settings().messages(), this::heightAt,
                new Names(id -> this.server.getOfflinePlayer(id).getName()));
        this.reading = null;
        this.looks.showAtOnce();
    }

    private <T> @NotNull EachOnce<T> each(@NotNull Supplier<Collection<T>> all) {
        if (!this.hasToCopy) {
            return new EachOnce<>(all);
        }
        List<T> copy = List.copyOf(all.get());
        return new EachOnce<>(() -> copy);
    }

    private double heightAt(@NotNull String world, int x, int z) {
        World at = this.server.getWorld(world);
        return at == null ? SEA : this.map.heights(at, x, z).map(heights -> (double) heights.roof()).orElse(SEA);
    }

    private void tick() {
        if (this.reading != null || this.isShowing || !this.looks.isDue(this.settings.secondsBetweenAll(), this.settings.secondsHeld(),
                System.currentTimeMillis())) {
            return;
        }
        this.isReadingShown = this.looks.takeShown(this.settings.secondsHeld());
        try {
            this.reader.forgetChunks();
            this.reading = new Reading();
            this.plugin.smallSteps().begin(this.reading);
        } catch (RuntimeException | LinkageError ex) {
            dropReading();
            tell("Could not read the lands of Lands. The map keeps those it has.", ex);
        }
    }

    private void dropReading() {
        this.reading = null;
        if (this.isReadingShown) {
            this.looks.showNext();
        }
    }

    private void show(@NotNull Reading all) {
        try {
            all.show();
            tell("", null);
        } catch (RuntimeException | LinkageError ex) {
            if (all.isShown) {
                this.looks.showNext();
            }
            tell("Could not show the lands of Lands. The map keeps those it has.", ex);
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
        this.reading = null;
        this.news.close();
        this.worker.shutdownNow();
        this.heads.close();
        this.layers.values().forEach(MarkerLayer::delete);
    }
}
