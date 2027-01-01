package com.minecraftcitiesnetwork.prettymap.marker.bukkit;

import com.minecraftcitiesnetwork.prettymap.Sched;
import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.marker.Icons;
import com.minecraftcitiesnetwork.prettymap.marker.MarkerBook;
import com.minecraftcitiesnetwork.prettymap.marker.MarkerFile;
import com.minecraftcitiesnetwork.prettymap.marker.MarkerNews;
import com.minecraftcitiesnetwork.prettymap.marker.Reading;
import com.minecraftcitiesnetwork.prettymap.settings.LayerSettings;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import com.minecraftcitiesnetwork.prettymap.web.MapServer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.key.Keyed;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Keeps the markers of all plugins and of the owner's file, whether or not the map itself is running. */
public final class MarkerService implements PrettyMapApi, MapServer.Extras, Listener, AutoCloseable {

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]{1,64}");

    /** Where the heights come from. */
    @FunctionalInterface
    public interface Ground {

        /** Null where nothing is drawn, or while there is no map. */
        @Nullable Heights at(@NotNull String worldId, int x, int z);
    }

    private final Plugin plugin;
    private final Ground ground;
    private final MarkerBook book = new MarkerBook();
    private final MarkerNews news;
    private final Icons icons;
    private final MarkerFile file;
    /** Compares and sends, and reads the owner's file, so that the server never waits for that. */
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("PrettyMap markers").daemon().factory());
    private volatile boolean isClosed;

    /** @param folder where the owner's markers and icons lie */
    public MarkerService(@NotNull Plugin plugin, @NotNull Path folder, @NotNull Ground ground) {
        this.plugin = plugin;
        this.ground = ground;
        this.news = new MarkerNews(this.book, plugin.getLogger());
        this.icons = new Icons(folder);
        this.file = new MarkerFile(folder, this.book);
    }

    public void start() {
        this.plugin.getServer().getServicesManager().register(PrettyMapApi.class, this, this.plugin, ServicePriority.Normal);
        this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
        this.thread.scheduleWithFixedDelay(this.news, 1, 1, TimeUnit.SECONDS);
    }

    /**
     * Reads markers.yml and the folder with icons again. Main thread only, but the work is done elsewhere, one reading
     * after the other.
     *
     * @param whenRead hears on the main thread what was left out, or null when nothing could be read and all stays as it
     *                 was. Nobody hears anything once the plugin is disabled
     */
    public void readFiles(@NotNull Consumer<@Nullable List<String>> whenRead) {
        Map<String, Key> worlds = new HashMap<>();
        for (World world : this.plugin.getServer().getWorlds()) {
            worlds.put(world.getName(), world.key());
            worlds.put(world.key().asString(), world.key());
        }
        this.thread.execute(() -> {
            List<String> problems = null;
            Runnable show = () -> { };
            try {
                Reading pictures = this.icons.read();
                Reading markers = this.file.read(worlds::get);
                problems = Stream.of(pictures, markers).flatMap(one -> one.problems().stream()).toList();
                show = () -> {
                    pictures.show().run();
                    markers.show().run();
                };
            } catch (IOException | RuntimeException ex) {
                if (!this.isClosed) {
                    this.plugin.getLogger().log(Level.WARNING, "Could not read markers.yml or the icons.", ex);
                }
            }
            finish(problems, show, whenRead);
        });
    }

    /** Does nothing any more once this is closed. */
    private synchronized void finish(@Nullable List<String> problems, @NotNull Runnable show,
                                     @NotNull Consumer<@Nullable List<String>> whenRead) {
        if (this.isClosed || !this.plugin.isEnabled()) {
            return;
        }
        show.run();
        if (problems != null) {
            problems.forEach(problem -> this.plugin.getLogger().warning("Left out of the map: " + problem));
        }
        Sched.main(this.plugin, () -> whenRead.accept(problems));
    }

    /** From now on the pages of this world hear about its markers. */
    public void open(@NotNull String worldId, @NotNull LiveFeed feed) {
        this.news.open(worldId, feed);
    }

    /** The names of all layers of markers, by their ids: those of plugins, of modules and of markers.yml. From any thread. */
    public @NotNull Map<String, String> layerNames() {
        return this.book.names();
    }

    private static @NotNull String nameOf(@NotNull Plugin owner) {
        return owner.getName().toLowerCase(Locale.ROOT);
    }

    @Override
    public @NotNull MarkerLayer layer(@NotNull Plugin owner, @NotNull String id, @NotNull String name) {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("The id of a layer has up to 64 lowercase letters, digits, dots, dashes"
                    + " and underscores: " + id);
        }
        if (!owner.isEnabled()) {
            throw new IllegalStateException(owner.getName() + " is not enabled, so nobody would remove its layer");
        }
        return this.book.layer(nameOf(owner) + ":" + id, name);
    }

    @Override
    public @NotNull String addIcon(@NotNull Plugin owner, @NotNull String name, byte @NotNull [] png) {
        return this.icons.add(nameOf(owner), name, png);
    }

    @Override
    public @NotNull Optional<Heights> heights(@NotNull Keyed world, int x, int z) {
        Key key = world.key();
        return Optional.ofNullable(this.ground.at(MapWorld.idOf(key.namespace(), key.value()), x, z));
    }

    @EventHandler
    public void onPluginDisable(@NotNull PluginDisableEvent event) {
        String owner = nameOf(event.getPlugin());
        this.book.deleteLayers(id -> id.startsWith(owner + ":"));
        this.icons.removeAllOf(owner);
    }

    @Override
    public byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) throws IOException {
        return layerId == null ? this.news.all(worldId) : this.news.layer(worldId, layerId);
    }

    @Override
    public void showLayers(@NotNull Map<String, LayerSettings> layers) {
        this.news.showLayers(layers);
    }

    @Override
    public byte @Nullable [] icon(@NotNull String name) {
        return this.icons.get(name);
    }

    @Override
    public byte @Nullable [] appIcon() {
        return this.icons.app();
    }

    /** From now on pages hear of no change. They can still load what there was last. */
    public synchronized void stop() {
        this.isClosed = true;
        this.thread.shutdownNow();
    }

    /** Also lets go of all markers: other plugins may keep this for as long as the server runs. */
    @Override
    public void close() {
        stop();
        this.book.deleteLayers(id -> true);
        this.news.close();
    }
}
