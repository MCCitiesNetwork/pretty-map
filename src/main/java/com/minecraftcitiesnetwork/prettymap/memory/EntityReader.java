package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.build.EntityLooks;
import com.minecraftcitiesnetwork.prettymap.build.HangingLooks;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import io.papermc.paper.datacomponent.item.MapId;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.bukkit.Art;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Painting;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Finds out what hangs or stands in loaded chunks without being a block, where something of that came or went. Only the main thread may
 * look at that, for a moment in each tick. Whatever no event tells of shows once the server has saved it.
 */
final class EntityReader implements Listener {

    private static final long NANOS_PER_TICK = 300_000;
    /** What a map shows is copied again after so long at the earliest, in milliseconds, however often its frame is looked at. */
    private static final long SAME_MAP_EVERY = 5000;
    private static final NamespacedKey FURNITURE = NamespacedKey.fromString(EntityLooks.FURNITURE);
    /** The sides in the order of their numbers in the game. */
    private static final List<BlockFace> SIDES = List.of(BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST);

    /** One as the server knows it. What it looks like is worked out later, as that takes longer than all the rest. */
    private record Seen(@NotNull UUID id, @NotNull Supplier<List<BlockDetail>> looks) {
    }

    /** A chunk that is just being looked at. That can take several ticks, as some builds have thousands of displays in one. */
    private static final class Work {

        private final Chunk chunk;
        private final Entity[] entities;
        private final List<Seen> found = new ArrayList<>();
        private int next;

        private Work(@NotNull Chunk chunk) {
            this.chunk = chunk;
            this.entities = chunk.getEntities();
        }
    }

    private final Plugin plugin;
    private final World world;
    private final Map<String, String> paintings;
    private volatile Set<BlockDetail.Kind> sought = Set.of();
    private final Set<ChunkPlace> asked = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean isScheduled = new AtomicBoolean();
    private final Map<ChunkPlace, List<Seen>> found = new ConcurrentHashMap<>();
    private final DisplayReader displays;
    private @Nullable Work work;
    private final @Nullable ServerMaps maps;
    /** The numbers of maps whose colours are wanted, and when those were copied that were. Only the main thread uses both. */
    private final Set<Integer> mapsWanted = new LinkedHashSet<>();
    private final Map<Integer, Long> mapsSeen = new HashMap<>();
    private final Map<Integer, LiveChunks.Painted> painted = new ConcurrentHashMap<>();

    /** Main thread only. @param maps null when nobody can tell what maps show */
    EntityReader(@NotNull Plugin plugin, @NotNull World world, @NotNull BlockDefaults defaults, @Nullable ServerMaps maps) {
        this(plugin, world, known(defaults), maps);
    }

    /** @param paintings what paintings look like, and blocks with the usual properties, by their names */
    EntityReader(@NotNull Plugin plugin, @NotNull World world, @NotNull Map<String, String> paintings, @Nullable ServerMaps maps) {
        this.plugin = plugin;
        this.world = world;
        this.maps = maps;
        this.displays = new DisplayReader(plugin, this::ask);
        this.paintings = paintings;
    }

    private static @NotNull Map<String, String> known(@NotNull BlockDefaults defaults) {
        Map<String, String> known = new HashMap<>(RegistryAccess.registryAccess().getRegistry(RegistryKey.PAINTING_VARIANT).stream()
                .collect(Collectors.toUnmodifiableMap(EntityReader::nameOf, art -> HangingLooks.modelOf(art.assetId().asString(), art.getBlockWidth(), art.getBlockHeight()))));
        // Files leave out the properties of a block that has the usual ones
        known.putAll(defaults.states());
        return known;
    }

    private static @NotNull String nameOf(@NotNull Art art) {
        return String.valueOf(RegistryAccess.registryAccess().getRegistry(RegistryKey.PAINTING_VARIANT).getKey(art));
    }

    @NotNull Map<String, String> paintings() {
        return this.paintings;
    }

    /** What to look for. From the thread of the map. */
    void seek(@NotNull Set<BlockDetail.Kind> kinds) {
        this.sought = kinds;
    }

    /** Main thread only. */
    void stop() {
        HandlerList.unregisterAll(this);
        this.displays.stop();
        this.work = null;
    }

    /** Null for what the map does not show. */
    private static @Nullable BlockDetail.Kind kindOf(@NotNull Entity entity) {
        return switch (entity) {
            case Painting ignored -> BlockDetail.Kind.PAINTING;
            case ItemFrame ignored -> BlockDetail.Kind.FRAME;
            case ItemDisplay ignored -> BlockDetail.Kind.DISPLAY;
            case BlockDisplay ignored -> BlockDetail.Kind.DISPLAY;
            case TextDisplay ignored -> BlockDetail.Kind.TEXT;
            default -> null;
        };
    }

    private boolean isSought(@NotNull Entity entity) {
        BlockDetail.Kind kind = kindOf(entity);
        return kind != null && this.sought.contains(kind);
    }

    /** By the next tick it hangs there, and holds what somebody has just put into it. */
    private void mark(@NotNull Entity entity) {
        if (isSought(entity) && entity.getWorld().equals(this.world)) {
            Location at = entity.getLocation();
            ask(new ChunkPlace(at.getBlockX() >> 4, at.getBlockZ() >> 4));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(@NotNull EntitySpawnEvent event) {
        if (!(event.getEntity() instanceof Display display)) {
            mark(event.getEntity());
        } else if (isSought(display) && display.getWorld().equals(this.world)) {
            this.displays.appeared(display);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHang(@NotNull HangingPlaceEvent event) {
        mark(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(@NotNull EntityRemoveEvent event) {
        if (event.getCause() != EntityRemoveEvent.Cause.UNLOAD && DisplayReader.isKnown(event.getEntity())) {
            mark(event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChange(@NotNull PlayerItemFrameChangeEvent event) {
        mark(event.getItemFrame());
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
            this.plugin.getLogger().log(Level.FINE, "Nobody looks at entities any more", ex);
        }
    }

    private void answer() {
        // Whoever asks from here on starts another round
        this.isScheduled.set(false);
        long end = System.nanoTime() + NANOS_PER_TICK;
        try {
            copyMaps(end);
            goOn(end);
            for (Iterator<ChunkPlace> next = this.asked.iterator(); this.work == null && next.hasNext();) {
                ChunkPlace place = next.next();
                // First, as it may change once more and be asked for again
                next.remove();
                if (this.world.isChunkLoaded(place.x(), place.z())) {
                    Chunk chunk = this.world.getChunkAt(place.x(), place.z());
                    // They come a little after their blocks, and until then the file knows best
                    if (chunk.isEntitiesLoaded()) {
                        this.work = new Work(chunk);
                        goOn(end);
                    }
                }
                if (System.nanoTime() >= end) {
                    break;
                }
            }
        } finally {
            // Also when one chunk fails, as nobody asks for the others again
            if (!(this.work == null && this.asked.isEmpty() && this.mapsWanted.isEmpty()) && this.isScheduled.compareAndSet(false, true)) {
                // Without a delay the server would go on with this in the same tick
                schedule(1);
            }
        }
    }

    /** Those left over at the end of the time come in the next tick. */
    private void copyMaps(long end) {
        long now = System.currentTimeMillis();
        this.mapsSeen.values().removeIf(at -> now - at >= SAME_MAP_EVERY);
        for (Iterator<Integer> next = this.mapsWanted.iterator(); next.hasNext() && System.nanoTime() < end;) {
            int map = next.next();
            next.remove();
            byte[] colours = this.maps == null || this.mapsSeen.putIfAbsent(map, now) != null ? null : this.maps.colours(map);
            if (colours != null) {
                this.painted.put(map, new LiveChunks.Painted(colours, now));
            }
        }
    }

    /** Looks at the rest of a chunk, or as much of it as there is time for. */
    private void goOn(long end) {
        Work now = this.work;
        // Whatever unloads it saves it as well
        for (; now != null && now.chunk.isLoaded() && now.next < now.entities.length; now.next++) {
            if (now.next > 0 && System.nanoTime() >= end) {
                return;
            }
            Entity entity = now.entities[now.next];
            try {
                // It may have gone since the first of these ticks
                if (isSought(entity) && entity.isValid() && entity.isPersistent() && entity.isVisibleByDefault()
                        && !entity.getPersistentDataContainer().has(FURNITURE)) {
                    Supplier<List<BlockDetail>> looks = looks(entity);
                    if (looks != null) {
                        now.found.add(new Seen(entity.getUniqueId(), looks));
                    }
                }
            } catch (RuntimeException | Error ex) {
                // It would fail again each time, and nobody would ever come to the next
                this.plugin.getLogger().log(Level.WARNING, "Could not look at the entity " + entity.getUniqueId() + " in " + this.world.getName()
                        + ". The map leaves it out.", ex);
            }
        }
        if (now != null && now.chunk.isLoaded()) {
            // First, so that a frame mostly comes together with what its map shows
            copyMaps(end);
            this.found.put(new ChunkPlace(now.chunk.getX(), now.chunk.getZ()), now.found);
        }
        this.work = null;
    }

    /** Asks the entity only for what another thread cannot. */
    private @Nullable Supplier<List<BlockDetail>> looks(@NotNull Entity entity) {
        Location place = entity.getLocation();
        Vector3d at = new Vector3d(place.getX(), place.getY(), place.getZ());
        return switch (entity) {
            case Painting painting -> {
                Art art = painting.getArt();
                yield () -> HangingLooks.painting(at, place.getYaw(), this.paintings.get(nameOf(art)));
            }
            case ItemFrame frame -> {
                String block = !frame.isVisible() ? null : frame instanceof GlowItemFrame ? "minecraft:glow_item_frame" : "minecraft:item_frame";
                int side = SIDES.indexOf(frame.getFacing());
                int eighths = frame.getRotation().ordinal();
                ItemStack item = frame.getItem();
                MapId map = this.sought.contains(BlockDetail.Kind.MAP) ? item.getData(DataComponentTypes.MAP_ID) : null;
                if (map != null) {
                    this.mapsWanted.add(map.id());
                }
                boolean glows = frame instanceof GlowItemFrame;
                yield () -> HangingLooks.frame(at, block, side, eighths, itemOf(item, HangingLooks.HELD), map == null ? null : HangingLooks.map(map.id(), glows));
            }
            case Display display -> DisplayReader.looks(display);
            default -> null;
        };
    }

    /** @param item one that nobody else has. @param place how it is held, as models name that */
    static @Nullable ItemLook itemOf(@NotNull ItemStack item, @NotNull String place) {
        if (item.isEmpty()) {
            return null;
        }
        Key model = item.getData(DataComponentTypes.ITEM_MODEL);
        CustomModelData numbers = item.getData(DataComponentTypes.CUSTOM_MODEL_DATA);
        DyedItemColor dye = item.getData(DataComponentTypes.DYED_COLOR);
        return EntityLooks.item(item.getType().getKey().asString(), model == null ? null : model.asString(), item.hasData(DataComponentTypes.PROFILE), place,
                numbers == null || numbers.floats().isEmpty() ? 0 : numbers.floats().getFirst(), dye == null ? -1 : dye.color().asRGB() & 0xffffff);
    }

    /** What maps in those frames show, when the server can tell. From the thread of the map. */
    @NotNull Map<Integer, LiveChunks.Painted> takeMaps() {
        Map<Integer, LiveChunks.Painted> taken = new HashMap<>();
        for (Integer map : this.painted.keySet()) {
            taken.put(map, Objects.requireNonNull(this.painted.remove(map)));
        }
        return taken;
    }

    /** What was found since this was last asked. From the thread of the map. */
    @NotNull Map<ChunkPlace, List<LiveChunks.Entity>> take() {
        Map<ChunkPlace, List<LiveChunks.Entity>> taken = new HashMap<>();
        for (ChunkPlace chunk : this.found.keySet()) {
            taken.put(chunk, Objects.requireNonNull(this.found.remove(chunk)).stream().map(seen -> new LiveChunks.Entity(seen.id, seen.looks.get()))
                    .filter(entity -> !entity.looks().isEmpty()).toList());
        }
        return taken;
    }
}
