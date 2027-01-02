package com.minecraftcitiesnetwork.prettymap.directions;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The stops of Directions on the map, from {@link #start} until {@link #close}. */
final class DirectionsMap implements AutoCloseable {

    private static final long SECOND = 20;

    private final Plugin plugin;
    private final PrettyMapApi map;
    private final Stops stops;
    private final Path folder;
    private final BukkitTask rounds;
    /** Main thread only. Directions does not tell when its files are read again, so they are looked at now and then. */
    private int secondsSinceAll;
    private volatile StopSettings settings;
    private String lastProblem = "";
    /** Guarded by this. */
    private boolean isClosed;

    private DirectionsMap(@NotNull Plugin plugin, @NotNull PrettyMapApi map, @NotNull StopSettings settings) {
        this.plugin = plugin;
        this.map = map;
        this.folder = plugin.getDataFolder().toPath().resolveSibling("Directions");
        this.stops = new Stops((id, name) -> map.layer(plugin, "directions." + id, name), this::icon);
        use(settings);
        this.rounds = plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookAgain, 0, SECOND);
    }

    /** What is on the map stays there until the files are read again, which begins within a second. Main thread only. */
    void use(@NotNull StopSettings settings) {
        this.settings = settings;
        this.secondsSinceAll = settings.secondsBetweenAll();
    }

    static @NotNull DirectionsMap start(@NotNull Plugin plugin, @NotNull StopSettings settings) {
        return new DirectionsMap(plugin,
                Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class)), settings);
    }

    /** Bukkit lists the worlds only on the main thread. Reading files and looking up regions is not for that thread. */
    private void lookAgain() {
        if (++this.secondsSinceAll < this.settings.secondsBetweenAll()) {
            return;
        }
        this.secondsSinceAll = 0;
        List<World> worlds = List.copyOf(this.plugin.getServer().getWorlds());
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> show(worlds));
    }

    private synchronized void show(@NotNull List<World> worlds) {
        if (this.isClosed) {
            return;
        }
        try {
            this.stops.show(Network.read(this.folder), this.settings, regionId -> place(worlds, regionId), worlds);
            this.lastProblem = "";
        } catch (IOException | InvalidConfigurationException ex) {
            // Said once, not every minute
            if (!this.lastProblem.equals(ex.toString())) {
                this.lastProblem = ex.toString();
                this.plugin.getLogger().log(Level.WARNING, "Could not read the lines of Directions. The old ones stay on the map.", ex);
            }
        }
    }

    /** Where the region of a stop is. Null when there is none of that name. */
    private static @Nullable Place place(@NotNull List<World> worlds, @NotNull String regionId) {
        for (World world : worlds) {
            RegionManager regions = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
            ProtectedRegion region = regions == null ? null : regions.getRegion(regionId);
            if (region != null) {
                var low = region.getMinimumPoint();
                var high = region.getMaximumPoint();
                return new Place(world, (low.x() + high.x() + 1) / 2.0, low.y() + 2.0, (low.z() + high.z() + 1) / 2.0);
            }
        }
        return null;
    }

    /** What an icon is called on the map: one that comes with the module, or the owner's own. */
    private @NotNull String icon(@NotNull String name) {
        if (!List.of("bus", "train").contains(name)) {
            return name;
        }
        try (InputStream picture = Objects.requireNonNull(
                DirectionsMap.class.getResourceAsStream("/" + name + ".png"))) {
            return this.map.addIcon(this.plugin, "directions-" + name, picture.readAllBytes());
        } catch (IOException ex) {
            this.plugin.getLogger().log(Level.WARNING, "Could not read the picture " + name + ".png", ex);
            return "dot";
        }
    }

    @Override
    public synchronized void close() {
        this.isClosed = true;
        this.rounds.cancel();
        this.stops.close();
    }

    record Place(@NotNull World world, double x, double y, double z) {
    }
}
