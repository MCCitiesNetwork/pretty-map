package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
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
    private final BooleanSupplier hasFaces;
    private final List<BukkitTask> watches = new ArrayList<>();

    PlayerMap(@NotNull PrettyMapPlugin plugin, @NotNull Path faces, @NotNull BooleanSupplier hasFaces) {
        this.plugin = plugin;
        this.store = new FaceStore(faces, FaceStore.MOJANG, SKIN_WITHIN, plugin.getLogger());
        this.hasFaces = hasFaces;
    }

    /** This world is on the map, and its pages listen to the feed. Main thread only. */
    void open(@NotNull World world, @NotNull LiveFeed feed) {
        this.watches.add(this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, new PlayerWatch(world, this.plugin::isOnMap, feed,
                new MapChoices(this.plugin), new PlayerFaces(this.store), this.hasFaces), SECOND, SECOND));
    }

    /** The PNG file of a face, or null when there is none with this key. From any thread. */
    byte @Nullable [] face(@NotNull String key) throws IOException {
        return this.store.read(key);
    }

    @Override
    public void close() {
        this.watches.forEach(BukkitTask::cancel);
        this.store.close();
    }
}
