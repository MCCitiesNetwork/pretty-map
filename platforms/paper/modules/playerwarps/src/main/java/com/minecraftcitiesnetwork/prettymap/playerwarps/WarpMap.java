package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.steps.KeptMarkers;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.steps.Sought;
import com.minecraftcitiesnetwork.prettymap.steps.ToRead;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import com.olziedev.playerwarps.api.PlayerWarpsAPI;
import com.olziedev.playerwarps.api.events.update.PlayerWarpUpdateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpCreateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpRemoveEvent;
import com.olziedev.playerwarps.api.warp.Warp;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The warps of PlayerWarps on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>After a change only the warps that PlayerWarps names are read again. All of them are read now and then, a little in each tick.
 */
final class WarpMap implements AutoCloseable {

    private static final int TICKS_BETWEEN_LOOKS = 20;
    /**
     * PlayerWarps tells of a change before it makes it, and may ask its database in between. When the first look comes too
     * early, the second sees it.
     */
    private static final int LOOKS_AFTER_CHANGE = 2;
    private static final List<Class<? extends Event>> CHANGES =
            List.of(PlayerWarpCreateEvent.class, PlayerWarpRemoveEvent.class, PlayerWarpUpdateEvent.class);
    private static final List<String> OWN_ICONS = List.of("warp", "server-warp", "sponsored-warp");

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final ExecutorService worker;
    private final MarkerLayer layer;
    private final Map<String, String> icons;
    private final KeptMarkers<Place> shown;
    private WarpSettings settings;
    private KeptMarkers.Look<Place> look;
    private final Listener changes = new Listener() {
    };
    private final BukkitTask looks;
    /** By the numbers of the warps. PlayerWarps tells of some changes on other threads. */
    private final ToRead<Long> toRead = new ToRead<>(LOOKS_AFTER_CHANGE, TICKS_BETWEEN_LOOKS);
    /** The one of the last look. PlayerWarps has another one after each reload, and none while it is still starting. */
    private @Nullable PlayerWarpsAPI api;
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. What changes meanwhile is read at the next look. */
    private final class Reading implements SmallSteps.Work {

        private final KeptMarkers.Look<Place> look = WarpMap.this.look;
        private final ToRead.Look<Long> when;
        /** Null for all. */
        private final Set<Long> asked;
        private final UUID ofServer;
        private final PlayerWarpsAPI api;
        /** Null until the first step, as listing them all takes a while. */
        private @Nullable Sought<Warp> left;
        private final Set<Key> worlds = new HashSet<>();
        private final Map<World, Where> open = new HashMap<>();
        private final List<KeptMarkers.Found<Place>> found = new ArrayList<>();

        private Reading(@NotNull PlayerWarpsAPI api, @NotNull ToRead.Look<Long> when) {
            this.when = when;
            this.asked = when.asked();
            this.ofServer = api.getConsoleUUID();
            this.api = api;
            for (World world : WarpMap.this.server.getWorlds()) {
                this.worlds.add(world.getKey());
                Where where = new Where(world.getKey(), world.getName());
                if (WarpMap.this.settings.filter().mayShow(where.names())) {
                    this.open.put(world, where);
                }
            }
        }

        @Override
        public boolean goOn() {
            if (WarpMap.this.reading != this) {
                return false;
            }
            try {
                if (this.left == null) {
                    this.left = new Sought<>(new ArrayList<>(this.api.getPlayerWarps(false)),
                            warp -> this.asked == null || this.asked.contains(warp.getID()));
                    return true;
                }
                if (this.left.goOn(this::read)) {
                    return true;
                }
                WarpMap.this.worker.execute(this::show);
                WarpMap.this.lastProblem = "";
            } catch (RuntimeException | Error ex) {
                WarpMap.this.toRead.failed();
                tell(ex);
            }
            WarpMap.this.reading = null;
            return false;
        }

        private void read(@NotNull Warp warp) {
            KeptMarkers.Found<Place> one = WarpReader.read(warp, this.ofServer, this.open);
            if (one != null) {
                this.found.add(one);
            }
        }

        /** Not on the main thread. */
        private void show() {
            try {
                WarpMap.this.shown.show(this.worlds, this.asked == null ? null
                        : this.asked.stream().map(String::valueOf).collect(Collectors.toSet()), this.found, this.look);
                WarpMap.this.toRead.succeeded(this.when);
            } catch (RuntimeException | Error ex) {
                WarpMap.this.toRead.failed();
                WarpMap.this.logger.log(Level.WARNING, "Could not show the warps of PlayerWarps. The old ones stay on the map.", ex);
            }
        }
    }

    private WarpMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull WarpSettings settings,
                    @NotNull Map<String, String> icons) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        // One thread, so that older warps never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap playerwarps").factory());
        this.layer = map.layer(plugin, "playerwarps.warps", settings.name());
        this.shown = new KeptMarkers<>(this.layer);
        this.icons = icons;
        use(settings);
        for (Class<? extends Event> kind : CHANGES) {
            this.server.getPluginManager().registerEvent(kind, this.changes, EventPriority.MONITOR,
                    (ignored, event) -> hear(event, this.toRead), plugin);
        }
        this.looks = this.server.getScheduler().runTaskTimer(plugin, this::look, 0, TICKS_BETWEEN_LOOKS);
    }

    static @NotNull WarpMap start(@NotNull PrettyMapPlugin plugin, @NotNull WarpSettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Map<String, String> icons = new HashMap<>();
        for (String icon : OWN_ICONS) {
            icons.put(icon, map.addIcon(plugin, "playerwarps-" + icon, picture(icon)));
        }
        return new WarpMap(plugin, map, settings, icons);
    }

    private static byte @NotNull [] picture(@NotNull String icon) {
        try (InputStream picture = Objects.requireNonNull(WarpMap.class.getResourceAsStream("/" + icon + ".png"))) {
            return picture.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the picture " + icon + ".png", ex);
        }
    }

    /** What is on the map stays there until the next look, which is within a second. */
    void use(@NotNull WarpSettings settings) {
        this.layer.setName(settings.name());
        this.layer.setShownAtFirst(settings.isShownAtFirst());
        this.settings = settings;
        this.look = new WarpMarkers(settings, this.icons, ZoneId.systemDefault(), this.plugin.settings().messages())::of;
        this.reading = null;
        this.toRead.readAll();
    }

    /** From any thread. */
    static void hear(@NotNull Event event, @NotNull ToRead<Long> toRead) {
        Warp warp = switch (event) {
            case PlayerWarpRemoveEvent removed -> removed.getPlayerWarp();
            case PlayerWarpUpdateEvent updated -> updated.getUpdatedValue();
            // A new one may get its number only after PlayerWarps has told of it
            default -> null;
        };
        if (warp == null) {
            toRead.changeAnything();
        } else {
            toRead.change(warp.getID());
        }
    }

    /** Nothing is told when another server of the network changes a warp, or when a sponsored time ends. */
    private void look() {
        try {
            PlayerWarpsAPI now = PlayerWarpsAPI.getInstance();
            if (this.api != null && now != this.api) {
                // It may have other warps and tells of none of them
                this.toRead.changeAnything();
            }
            this.api = now;
            ToRead.Look<Long> next = this.toRead.next(this.reading == null, this.settings.secondsBetweenAll());
            if (next == null) {
                return;
            }
            if (now == null) {
                this.toRead.readAll();
                return;
            }
            this.reading = new Reading(now, next);
            this.plugin.smallSteps().begin(this.reading);
        } catch (RuntimeException | Error ex) {
            this.reading = null;
            this.toRead.failed();
            tell(ex);
        }
    }

    /** Said once, not at every look. */
    private void tell(@NotNull Throwable problem) {
        if (!this.lastProblem.equals(problem.toString())) {
            this.lastProblem = problem.toString();
            this.logger.log(Level.WARNING, "Could not read the warps of PlayerWarps. The old ones stay on the map.", problem);
        }
    }

    @Override
    public void close() {
        this.looks.cancel();
        this.reading = null;
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layer.delete();
    }
}
