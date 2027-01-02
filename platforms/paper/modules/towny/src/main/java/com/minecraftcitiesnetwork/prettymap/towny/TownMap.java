package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import com.minecraftcitiesnetwork.prettymap.steps.EachOnce;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.Roofs;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.steps.ToRead;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.TownyUniverse;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.Town;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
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
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Towny's towns and nations on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>Everything is read again after a change, a little in each tick, and another thread finds out what that looks like. However
 * many changes there are, this happens at most once a second.
 */
final class TownMap implements AutoCloseable {

    /** Towny tells of some changes before it makes them. When the first look comes too early, the second sees them. */
    private static final int LOOKS_AFTER_CHANGE = 2;
    /** One takes less than a microsecond, and asking the clock after each would be a good part of that. */
    private static final int TOWNS_AT_ONCE = 8;
    private static final List<String> OWN_ICONS = List.of(TownSettings.TOWN, TownSettings.CAPITAL, TownSettings.RUINED, TownSettings.OUTPOST);

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final Roofs roofs;
    private final ExecutorService worker;
    private final Map<TownLayer, MarkerLayer> layers = new EnumMap<>(TownLayer.class);
    /** For the worker only. */
    private final MarkerGroups<Object> shown = new MarkerGroups<>();
    private final Map<String, String> icons;
    private final TownyNews news;
    private final BukkitTask ticks;
    private TownSettings settings;
    private TownMarkers markers;
    private final ToRead<Object> toRead = new ToRead<>(LOOKS_AFTER_CHANGE, 1);
    /** Whether the worker still has what was read last. */
    private volatile boolean isShowing;
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. A town or nation that goes away meanwhile is gone after the next look. */
    private final class Reading implements SmallSteps.Work {

        private final ToRead.Look<Object> look;
        private final ShownFilter filter = TownMap.this.settings.filter();
        private final TownReader reader = new TownReader(TownMap.this.settings);
        private final TownMarkers markers = TownMap.this.markers;
        private final List<Where> worlds = TownMap.this.server.getWorlds().stream().map(world -> new Where(world.getKey(), world.getName())).toList();
        private final EachOnce<Town> townsLeft = new EachOnce<>(TownyUniverse.getInstance()::getTowns);
        private final EachOnce<Nation> nationsLeft = new EachOnce<>(TownyUniverse.getInstance()::getNations);
        private final Map<Town, TownFacts> towns = HashMap.newHashMap(TownyUniverse.getInstance().getTowns().size());
        private final List<NationFacts> nations = new ArrayList<>();
        private final int blockSize = TownySettings.getTownBlockSize();

        private Reading(@NotNull ToRead.Look<Object> look) {
            this.look = look;
        }

        @Override
        public boolean goOn() {
            if (TownMap.this.reading != this) {
                return false;
            }
            try {
                if (this.reader.readPeople()) {
                    return true;
                }
                if (readTowns()) {
                    return true;
                }
                Nation nation = this.nationsLeft.next();
                if (nation != null) {
                    this.nations.add(this.reader.nation(nation));
                    return true;
                }
                TownMap.this.isShowing = true;
                TownMap.this.worker.execute(this::showAll);
            } catch (RuntimeException | Error ex) {
                TownMap.this.isShowing = false;
                TownMap.this.toRead.failed();
                tell("Could not read the towns of Towny. The old ones stay on the map.", ex);
            }
            TownMap.this.reading = null;
            return false;
        }

        /** Returns whether there were any. */
        private boolean readTowns() {
            int read = 0;
            for (; read < TOWNS_AT_ONCE; read++) {
                Town town = this.townsLeft.next();
                if (town == null) {
                    break;
                }
                this.towns.put(town, this.reader.town(town));
            }
            // Also after the last ones, as those may have residents who are still to be read
            return read > 0;
        }

        /** Not on the main thread. */
        private void showAll() {
            try {
                Set<String> open = this.worlds.stream().filter(world -> this.filter.mayShow(world.names())).map(Where::name).collect(Collectors.toSet());
                List<TownFacts> all = this.towns.entrySet().stream()
                        .map(town -> this.reader.land(town.getKey(), town.getValue(), open)).toList();
                this.markers.show(TownMap.this.shown, TownMap.this.layers, this.worlds, all, this.nations, this.blockSize);
                TownMap.this.toRead.succeeded(this.look);
                tell("", null);
            } catch (RuntimeException | Error ex) {
                TownMap.this.toRead.failed();
                tell("Could not show the towns of Towny. The old ones stay on the map.", ex);
            } finally {
                TownMap.this.isShowing = false;
            }
        }
    }

    private TownMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull TownSettings settings, @NotNull Map<String, String> icons) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        this.roofs = new Roofs(map);
        this.icons = icons;
        // First of all, as this fails with a Towny that does not fit
        this.news = new TownyNews(plugin, this.toRead::changeAnything);
        // One thread, so that older towns never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap towny").factory());
        settings.layers().forEach((layer, head) -> this.layers.put(layer, map.layer(plugin, "towny." + layer.setting(), head.name())));
        use(settings);
        this.ticks = this.server.getScheduler().runTaskTimer(plugin, this::tick, 0, 1);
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
        this.markers = new TownMarkers(settings, this.icons, ZoneId.systemDefault(), this.plugin.settings().messages(), this.roofs::at);
        this.reading = null;
        this.toRead.readAll();
    }

    private void tick() {
        ToRead.Look<Object> look = this.toRead.next(this.reading == null && !this.isShowing, this.settings.secondsBetweenAll());
        if (look == null) {
            return;
        }
        try {
            this.reading = new Reading(look);
            this.roofs.use(this.reading.worlds);
            this.plugin.smallSteps().begin(this.reading);
        } catch (RuntimeException | Error ex) {
            this.reading = null;
            this.toRead.failed();
            tell("Could not read the towns of Towny. The old ones stay on the map.", ex);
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
        this.layers.values().forEach(MarkerLayer::delete);
    }
}
