package com.minecraftcitiesnetwork.prettymap.memory;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.PlacedHead;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out whose heads stand in loaded chunks. Only the main thread may look at that, so the thread of the map asks here, and the main
 * thread answers in its next ticks, for a moment in each.
 */
final class HeadReader {

    private static final long NANOS_PER_TICK = 300_000;

    private final Plugin plugin;
    private final World world;
    private final Set<ChunkPlace> asked = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean isScheduled = new AtomicBoolean();
    private final Map<ChunkPlace, List<PlacedHead>> found = new ConcurrentHashMap<>();

    HeadReader(@NotNull Plugin plugin, @NotNull World world) {
        this.plugin = plugin;
        this.world = world;
    }

    /** From the thread of the map. */
    void ask(@NotNull ChunkPlace chunk) {
        this.asked.add(chunk);
        if (this.isScheduled.compareAndSet(false, true)) {
            schedule();
        }
    }

    private void schedule() {
        try {
            this.plugin.getServer().getScheduler().runTask(this.plugin, this::answer);
        } catch (IllegalPluginAccessException ex) {
            // The server stops. The next start finds them in the files
            this.plugin.getLogger().log(Level.FINE, "Nobody looks for heads any more", ex);
        }
    }

    private void answer() {
        // Whoever asks from here on starts another round
        this.isScheduled.set(false);
        long end = System.nanoTime() + NANOS_PER_TICK;
        for (Iterator<ChunkPlace> next = this.asked.iterator(); next.hasNext();) {
            ChunkPlace chunk = next.next();
            // First, as it may change once more and be asked for again
            next.remove();
            if (this.world.isChunkLoaded(chunk.x(), chunk.z())) {
                this.found.put(chunk, headsIn(chunk));
            }
            if (System.nanoTime() >= end) {
                break;
            }
        }
        if (!this.asked.isEmpty() && this.isScheduled.compareAndSet(false, true)) {
            schedule();
        }
    }

    private @NotNull List<PlacedHead> headsIn(@NotNull ChunkPlace chunk) {
        List<PlacedHead> heads = new ArrayList<>();
        for (BlockState block : this.world.getChunkAt(chunk.x(), chunk.z()).getTileEntities(HeadReader::isHead, false)) {
            String skin = block instanceof Skull skull ? skin(skull.getProfile()) : null;
            if (skin != null) {
                heads.add(new PlacedHead(block.getX(), block.getY(), block.getZ(), skin));
            }
        }
        return heads;
    }

    private static boolean isHead(@NotNull Block block) {
        return block.getType() == Material.PLAYER_HEAD || block.getType() == Material.PLAYER_WALL_HEAD;
    }

    private static @Nullable String skin(@Nullable ResolvableProfile profile) {
        if (profile == null) {
            return null;
        }
        String textures = null;
        for (ProfileProperty property : profile.properties()) {
            textures = property.getName().equals("textures") ? property.getValue() : textures;
        }
        return PlacedHead.skin(textures, profile.name(), profile.uuid());
    }

    /** What was found since this was last asked. From the thread of the map. */
    @NotNull Map<ChunkPlace, List<PlacedHead>> take() {
        Map<ChunkPlace, List<PlacedHead>> taken = new HashMap<>();
        for (ChunkPlace chunk : this.found.keySet()) {
            taken.put(chunk, this.found.remove(chunk));
        }
        return taken;
    }
}
