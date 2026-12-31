package com.minecraftcitiesnetwork.prettymap.memory;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.minecraftcitiesnetwork.prettymap.anvil.BannerPattern;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Banner;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out which blocks of loaded chunks have a look of their own. Only the main thread may look at that, so the thread of the map asks
 * here, and the main thread answers in its next ticks, for a moment in each.
 */
final class DetailReader {

    private static final long NANOS_PER_TICK = 300_000;

    /** A block as the server knows it. What it looks like is worked out later, as that takes longer than all the rest. */
    private record Seen(int x, int y, int z, @NotNull Supplier<@Nullable String> look) {

        private @Nullable BlockDetail detail() {
            String look = this.look.get();
            return look == null ? null : new BlockDetail(this.x, this.y, this.z, look);
        }
    }

    private final Plugin plugin;
    private final World world;
    private volatile Set<BlockDetail.Kind> sought = Set.of();
    private final Set<ChunkPlace> asked = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean isScheduled = new AtomicBoolean();
    private final Map<ChunkPlace, List<Seen>> found = new ConcurrentHashMap<>();

    DetailReader(@NotNull Plugin plugin, @NotNull World world) {
        this.plugin = plugin;
        this.world = world;
    }

    /** Which kinds of blocks to look at. From the thread of the map. */
    void seek(@NotNull Set<BlockDetail.Kind> kinds) {
        this.sought = kinds;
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
            this.plugin.getLogger().log(Level.FINE, "Nobody looks at blocks any more", ex);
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
                this.found.put(chunk, look(chunk));
            }
            if (System.nanoTime() >= end) {
                break;
            }
        }
        if (!this.asked.isEmpty() && this.isScheduled.compareAndSet(false, true)) {
            schedule();
        }
    }

    private @NotNull List<Seen> look(@NotNull ChunkPlace chunk) {
        List<Seen> all = new ArrayList<>();
        for (BlockState block : this.world.getChunkAt(chunk.x(), chunk.z()).getTileEntities(block -> isSought(block.getType()), false)) {
            Supplier<@Nullable String> look = switch (block) {
                case Skull skull -> head(skull.getProfile());
                case Banner banner when banner.numberOfPatterns() > 0 -> banner(banner.getPatterns());
                default -> null;
            };
            if (look != null) {
                all.add(new Seen(block.getX(), block.getY(), block.getZ(), look));
            }
        }
        return all;
    }

    private boolean isSought(@NotNull Material block) {
        return block == Material.PLAYER_HEAD || block == Material.PLAYER_WALL_HEAD ? this.sought.contains(BlockDetail.Kind.HEAD)
                : Tag.BANNERS.isTagged(block) && this.sought.contains(BlockDetail.Kind.BANNER);
    }

    private static @Nullable Supplier<@Nullable String> head(@Nullable ResolvableProfile profile) {
        if (profile == null) {
            return null;
        }
        String textures = textures(profile);
        String name = profile.name();
        UUID id = profile.uuid();
        return () -> BlockDetail.skin(textures, name, id);
    }

    private static @NotNull Supplier<@Nullable String> banner(@NotNull List<Pattern> patterns) {
        Registry<PatternType> names = RegistryAccess.registryAccess().getRegistry(RegistryKey.BANNER_PATTERN);
        return () -> BannerPattern.look(patterns.stream().map(pattern -> {
            NamespacedKey name = names.getKey(pattern.getPattern());
            return name == null ? null : BannerPattern.of(pattern.getColor().name().toLowerCase(Locale.ROOT), name.toString());
        }).toList());
    }

    private static @Nullable String textures(@NotNull ResolvableProfile profile) {
        String textures = null;
        for (ProfileProperty property : profile.properties()) {
            textures = property.getName().equals("textures") ? property.getValue() : textures;
        }
        return textures;
    }

    /** What was found since this was last asked. From the thread of the map. */
    @NotNull Map<ChunkPlace, List<BlockDetail>> take() {
        Map<ChunkPlace, List<BlockDetail>> taken = new HashMap<>();
        for (ChunkPlace chunk : this.found.keySet()) {
            taken.put(chunk, this.found.remove(chunk).stream().map(Seen::detail).filter(Objects::nonNull).toList());
        }
        return taken;
    }
}
