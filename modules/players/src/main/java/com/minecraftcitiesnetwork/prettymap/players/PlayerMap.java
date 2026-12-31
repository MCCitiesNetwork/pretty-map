package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Looks where players are, for every world on the map, until {@link #close}. */
final class PlayerMap implements AutoCloseable {

    private static final long SECOND = 20;
    private static final Duration SKIN_WITHIN = Duration.ofSeconds(10);

    private final PrettyMapPlugin plugin;
    private final FaceStore store;
    private final Supplier<PlayerSettings> settings;
    private final Map<World, BukkitTask> watches = new HashMap<>();

    PlayerMap(@NotNull PrettyMapPlugin plugin, @NotNull Path faces, @NotNull Supplier<PlayerSettings> settings) {
        this.plugin = plugin;
        this.store = new FaceStore(faces, () -> settings.get().skinsFrom(), SKIN_WITHIN, plugin.getLogger());
        this.settings = settings;
    }

    /** This world is on the map, and its pages listen to the feed. Main thread only. */
    void open(@NotNull World world, @NotNull LiveFeed feed) {
        PlayerWatch watch = new PlayerWatch(world, this.plugin::isOnMap, feed, new PlayerRules(new MapChoices(this.plugin), this.settings),
                new PlayerFaces(this.store), this.settings);
        BukkitTask before = this.watches.put(world, this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, watch, SECOND, SECOND));
        if (before != null) {
            before.cancel();
        }
    }

    /** The PNG file of a face, or null when there is none with this key. From any thread. */
    byte @Nullable [] face(@NotNull String key) throws IOException {
        return this.store.read(key);
    }

    @Override
    public void close() {
        this.watches.values().forEach(BukkitTask::cancel);
        this.store.close();
    }
}
