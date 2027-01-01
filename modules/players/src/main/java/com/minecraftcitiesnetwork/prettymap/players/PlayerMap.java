package com.minecraftcitiesnetwork.prettymap.players;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Looks where players are, for every world on the map, until {@link #close}. */
final class PlayerMap implements AutoCloseable {

    private static final long SECOND = 20;
    private static final Duration SKIN_WITHIN = Duration.ofSeconds(10);
    private static final Duration IDLE = Duration.ofSeconds(10);

    private final PrettyMapPlugin plugin;
    private final FaceStore store;
    private final Supplier<PlayerSettings> settings;
    private final Map<World, Running> watches = new HashMap<>();
    /** One after the other, and the thread ends while nobody looks. */
    private final ExecutorService beside = new ThreadPoolExecutor(0, 1, IDLE.toSeconds(), TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            Thread.ofPlatform().name("PrettyMap players").daemon().factory());

    private record Running(@NotNull PlayerWatch watch, @NotNull BukkitTask task) {

        void end() {
            this.task.cancel();
            this.watch.close();
        }
    }

    PlayerMap(@NotNull PrettyMapPlugin plugin, @NotNull Path faces, @NotNull Supplier<PlayerSettings> settings) {
        this.plugin = plugin;
        this.store = new FaceStore(faces, () -> settings.get().skinsFrom(), SKIN_WITHIN, plugin.getLogger());
        this.settings = settings;
        PlayerProfile nobody = plugin.getServer().createProfile(Rehearsal.NOBODY);
        this.beside.execute(() -> Rehearsal.run(nobody));
    }

    /** This world is on the map, and its pages listen to the feed. Main thread only. */
    void open(@NotNull World world, @NotNull LiveFeed feed) {
        Running before = this.watches.remove(world);
        if (before != null) {
            before.end();
        }
        SpotReader reader = new SpotReader(world, this.plugin::isOnMap, new PlayerRules(new MapChoices(this.plugin), this.settings),
                new PlayerFaces(this.store));
        PlayerWatch watch = new PlayerWatch(world, reader, feed, this.settings, this.plugin.smallSteps(), this.beside);
        this.watches.put(world, new Running(watch, this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, watch, SECOND, SECOND)));
    }

    /** The PNG file of a face, or null when there is none with this key. From any thread. */
    byte @Nullable [] face(@NotNull String key) throws IOException {
        return this.store.read(key);
    }

    @Override
    public void close() {
        this.watches.values().forEach(Running::end);
        this.watches.clear();
        this.beside.shutdown();
        this.store.close();
    }
}
