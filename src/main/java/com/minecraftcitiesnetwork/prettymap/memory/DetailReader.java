package com.minecraftcitiesnetwork.prettymap.memory;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.minecraftcitiesnetwork.prettymap.anvil.BannerPattern;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import com.minecraftcitiesnetwork.prettymap.steps.ClassesAhead;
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
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Banner;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.Skull;
import org.bukkit.block.banner.Pattern;
import org.bukkit.block.banner.PatternType;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out which blocks of loaded chunks have a look of their own. Only the main thread may look at that, so the thread of the map asks
 * here, and the main thread answers in its next ticks, for a moment in each.
 */
final class DetailReader implements Listener {

    private static final long NANOS_PER_TICK = 300_000;

    /** A block as the server knows it. What it looks like is worked out later, as that takes longer than all the rest. */
    private record Seen(int x, int y, int z, @NotNull Supplier<@Nullable String> look) {

        private @Nullable BlockDetail detail() {
            String look = this.look.get();
            return look == null ? null : new BlockDetail(this.x, this.y, this.z, look);
        }
    }

    /** A chunk that is just being looked at. That can take several ticks, as some builds have thousands of heads in one. */
    private record Work(@NotNull ChunkPlace chunk, @NotNull Iterator<BlockState> left, @NotNull List<Seen> found) {

        private Work(@NotNull ChunkPlace chunk, @NotNull Iterator<BlockState> left) {
            this(chunk, left, new ArrayList<>());
        }
    }

    private final Plugin plugin;
    private final World world;
    private final EntityReader entities;
    private volatile Set<BlockDetail.Kind> sought = Set.of();
    private final Set<ChunkPlace> asked = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean isScheduled = new AtomicBoolean();
    private final Map<ChunkPlace, List<Seen>> found = new ConcurrentHashMap<>();
    /** Main thread only. */
    private @Nullable Work work;

    /** @param maps null when nobody can tell what maps show */
    DetailReader(@NotNull Plugin plugin, @NotNull World world, @NotNull BlockDefaults defaults, @Nullable ServerMaps maps) {
        this(plugin, world, new EntityReader(plugin, world, defaults, maps));
        // Whoever asks for the first state has the server list all kinds of blocks, which takes 7 ms. Here nobody plays yet
        Material.OAK_SIGN.createBlockData().createBlockState();
    }

    DetailReader(@NotNull Plugin plugin, @NotNull World world, @NotNull EntityReader entities) {
        this.plugin = plugin;
        this.world = world;
        this.entities = entities;
    }

    /** The same for what is no block. */
    @NotNull EntityReader entities() {
        return this.entities;
    }

    /** Which kinds of blocks to look at. From the thread of the map. */
    void seek(@NotNull Set<BlockDetail.Kind> kinds) {
        ClassesAhead.load(DetailReader.class, EntityReader.class, DisplayReader.class);
        this.sought = kinds;
        this.entities.seek(kinds);
    }

    /** Nobody writes before the sign stands there, and then its block stays the same. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWrite(@NotNull SignChangeEvent event) {
        if (this.sought.contains(BlockDetail.Kind.SIGN) && event.getBlock().getWorld().equals(this.world)) {
            // By the next tick it says what was written
            ask(new ChunkPlace(event.getBlock().getX() >> 4, event.getBlock().getZ() >> 4));
        }
    }

    void stop() {
        HandlerList.unregisterAll(this);
        this.entities.stop();
        this.work = null;
    }

    /** From the thread of the map, and from the main thread. */
    void ask(@NotNull ChunkPlace chunk) {
        this.asked.add(chunk);
        if (this.isScheduled.compareAndSet(false, true)) {
            schedule(0);
        }
    }

    private void schedule(int ticks) {
        try {
            this.plugin.getServer().getScheduler().runTaskLater(this.plugin, this::answer, ticks);
        } catch (IllegalPluginAccessException ex) {
            // The server stops. The next start finds them in the files
            this.plugin.getLogger().log(Level.FINE, "Nobody looks at blocks any more", ex);
        }
    }

    private void answer() {
        // Whoever asks from here on starts another round
        this.isScheduled.set(false);
        long end = System.nanoTime() + NANOS_PER_TICK;
        try {
            goOn(end);
            for (Iterator<ChunkPlace> next = this.asked.iterator(); this.work == null && next.hasNext();) {
                ChunkPlace chunk = next.next();
                // First, as it may change once more and be asked for again
                next.remove();
                if (this.world.isChunkLoaded(chunk.x(), chunk.z())) {
                    this.work = new Work(chunk, this.world.getChunkAt(chunk.x(), chunk.z()).getTileEntities(block -> isSought(block.getType()), false).iterator());
                    goOn(end);
                }
                if (System.nanoTime() >= end) {
                    break;
                }
            }
        } finally {
            // Also when one chunk fails, as nobody asks for the others again
            if (!(this.work == null && this.asked.isEmpty()) && this.isScheduled.compareAndSet(false, true)) {
                // Without a delay the server would go on with this in the same tick
                schedule(1);
            }
        }
    }

    /** Looks at the rest of a chunk, or as much of it as there is time for. */
    private void goOn(long end) {
        Work now = this.work;
        if (now == null) {
            return;
        }
        // Whatever unloads it saves it as well
        boolean isThere = this.world.isChunkLoaded(now.chunk.x(), now.chunk.z());
        while (isThere && now.left.hasNext()) {
            BlockState block = now.left.next();
            try {
                Supplier<@Nullable String> look = look(block);
                if (look != null) {
                    now.found.add(new Seen(block.getX(), block.getY(), block.getZ(), look));
                }
            } catch (RuntimeException | Error ex) {
                this.plugin.getLogger().log(Level.WARNING, "Could not look at the block at " + block.getX() + ", " + block.getY() + ", " + block.getZ()
                        + " in " + this.world.getName() + ". The map leaves it out.", ex);
            }
            if (System.nanoTime() >= end && now.left.hasNext()) {
                return;
            }
        }
        if (isThere) {
            this.found.put(now.chunk, now.found);
        }
        this.work = null;
    }

    private static @Nullable Supplier<@Nullable String> look(@NotNull BlockState block) {
        return switch (block) {
            case Skull skull -> head(skull.getProfile());
            case Banner banner when banner.numberOfPatterns() > 0 -> banner(banner.getPatterns());
            case Sign sign -> sign(sign);
            default -> null;
        };
    }

    private boolean isSought(@NotNull Material block) {
        return block == Material.PLAYER_HEAD || block == Material.PLAYER_WALL_HEAD ? this.sought.contains(BlockDetail.Kind.HEAD)
                : Tag.BANNERS.isTagged(block) ? this.sought.contains(BlockDetail.Kind.BANNER)
                : Tag.ALL_SIGNS.isTagged(block) && this.sought.contains(BlockDetail.Kind.SIGN);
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

    private static @NotNull Supplier<@Nullable String> sign(@NotNull Sign sign) {
        Supplier<@Nullable SignText> front = side(sign.getSide(Side.FRONT));
        Supplier<@Nullable SignText> back = side(sign.getSide(Side.BACK));
        return () -> SignText.look(front.get(), back.get());
    }

    /** Every look gets a side of its own, which nobody writes on. The server puts its lines into another form only once somebody asks for them. */
    private static @NotNull Supplier<@Nullable SignText> side(@NotNull SignSide side) {
        String colour = side.getColor() == null ? null : side.getColor().name().toLowerCase(Locale.ROOT);
        boolean isGlowing = side.isGlowingText();
        return () -> SignText.of(colour, isGlowing, side.lines().stream().map(line -> SignText.tree(GsonComponentSerializer.gson().serializeToTree(line))).toList());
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
