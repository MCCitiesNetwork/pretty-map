package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.olziedev.playerwarps.api.PlayerWarpsAPI;
import com.olziedev.playerwarps.api.events.update.PlayerWarpUpdateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpCreateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpRemoveEvent;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** The warps of PlayerWarps on the map, from {@link #start} until {@link #close}. Main thread only. */
final class WarpMap implements AutoCloseable {

    private static final long TICKS_BETWEEN_LOOKS = 20;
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
    private WarpSettings settings;
    private WarpMarkers markers;
    private final Listener changes = new Listener() {
    };
    private final BukkitTask looks;
    /** PlayerWarps tells of some changes on other threads. */
    private volatile int looksToTake;
    private int looksSinceAll;
    private String lastProblem = "";

    private WarpMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull WarpSettings settings,
                    @NotNull Map<String, String> icons) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        // One thread, so that older warps never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap playerwarps").factory());
        this.layer = map.layer(plugin, "playerwarps.warps", settings.name());
        this.icons = icons;
        use(settings);
        for (Class<? extends Event> kind : CHANGES) {
            this.server.getPluginManager().registerEvent(kind, this.changes, EventPriority.MONITOR,
                    (ignored, event) -> this.looksToTake = LOOKS_AFTER_CHANGE, plugin);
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
        this.markers = new WarpMarkers(settings, this.icons, ZoneId.systemDefault(), this.plugin.settings().messages());
        this.looksToTake = Math.max(1, this.looksToTake);
    }

    private static @NotNull List<String> names(@NotNull World world) {
        return List.of(world.getName(), world.getKey().toString());
    }

    /** Nothing is told when another server of the network changes a warp, or when a sponsored time ends. */
    private void look() {
        if (this.looksToTake == 0 && ++this.looksSinceAll < this.settings.secondsBetweenAll()) {
            return;
        }
        // Another one after each reload of PlayerWarps, and none while it is still starting
        PlayerWarpsAPI api = PlayerWarpsAPI.getInstance();
        if (api == null) {
            return;
        }
        this.looksToTake = Math.max(0, this.looksToTake - 1);
        this.looksSinceAll = 0;
        try {
            Map<World, List<Place>> warps = WarpReader.read(api, this.server.getWorlds(),
                    world -> this.settings.filter().mayShow(names(world)));
            WarpMarkers now = this.markers;
            this.worker.execute(() -> show(warps, now));
            this.lastProblem = "";
        } catch (RuntimeException | LinkageError ex) {
            // Said once, not at every look
            if (!this.lastProblem.equals(ex.toString())) {
                this.lastProblem = ex.toString();
                this.logger.log(Level.WARNING, "Could not read the warps of PlayerWarps. The map keeps those it has.", ex);
            }
        }
    }

    private void show(@NotNull Map<World, List<Place>> warps, @NotNull WarpMarkers now) {
        try {
            warps.forEach((world, ofWorld) -> this.layer.replaceAll(world, now.of(names(world), ofWorld)));
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not show the warps of PlayerWarps. The map keeps those it has.", ex);
        }
    }

    @Override
    public void close() {
        this.looks.cancel();
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layer.delete();
    }
}
