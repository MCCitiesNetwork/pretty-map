package com.minecraftcitiesnetwork.prettymap.nexo;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.build.Props;
import com.nexomc.nexo.api.NexoFurniture;
import com.nexomc.nexo.api.events.NexoItemsLoadedEvent;
import com.nexomc.nexo.api.events.NexoMechanicsRegisteredEvent;
import com.nexomc.nexo.api.events.furniture.NexoFurnitureBreakEvent;
import com.nexomc.nexo.api.events.furniture.NexoFurnitureInteractEvent;
import com.nexomc.nexo.api.events.furniture.NexoFurniturePlaceEvent;
import com.nexomc.nexo.api.events.resourcepack.NexoPackFinishedEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The furniture of all worlds on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>What stands in chunks that are not loaded comes from the files of the world. After that events say where something
 * may be different, and those chunks are looked at again. Nexo does not tell of everything, such as doors that close by
 * themselves, so all loaded chunks with furniture are looked at by turns as well.
 */
final class FurnitureMap implements Listener, AutoCloseable {

    private static final NamespacedKey KEY = Objects.requireNonNull(NamespacedKey.fromString(SavedFurniture.KEY));
    /** How long to work in each tick, in nanoseconds. */
    private static final long WORK = 1_000_000;
    /** One chunk is looked at every so many ticks, even if nothing was heard of it. */
    private static final int TURN = 4;
    /** What a player does to furniture may show a little later: it is looked at until so many ticks have passed. */
    private static final int WATCH = 20;
    /** The ticks between two looks at the same chunk. */
    private static final int PAUSE = 5;
    /** It may change its neighbours as well, up to so many blocks away. */
    private static final int NEAR = 3;
    /** The map does not wait longer than this many ticks for Nexo to read its items. */
    private static final int PATIENCE = 1200;

    private final PrettyMapPlugin plugin;
    private final KeptPack pack;
    private final Notes notes = new Notes();
    private final FurnitureLooks looks;
    private final Map<World, WorldFurniture> worlds = new HashMap<>();
    private final Map<Spot, Watch> watched = new LinkedHashMap<>();
    /** Chunks of which the map has to know again how they look. */
    private final Deque<Spot> toPlace = new ArrayDeque<>();
    /** Loaded chunks of worlds whose files were just read. */
    private final Deque<Spot> toSee = new ArrayDeque<>();
    /** Worlds whose files were read, but which are not wholly ready for the map. */
    private final Set<World> almostReady = new HashSet<>();
    private final Deque<Spot> turns = new ArrayDeque<>();
    private FurnitureSettings settings;
    private BukkitTask task;
    private @Nullable Looking looking;
    private @Nullable Placing placing;
    private int tick;
    private boolean isNexoReady;
    private String lastProblem = "";

    private record Spot(@NotNull World world, @NotNull ChunkPlace chunk) {
    }

    /** When to look at a chunk next, and when for the last time. */
    private record Watch(int next, int last) {

        @NotNull Watch and(@NotNull Watch other) {
            return new Watch(Math.min(this.next, other.next), Math.max(this.last, other.last));
        }
    }

    /** A chunk that is just being looked at. That can take several ticks, as halls have thousands of pieces in one. */
    private static final class Looking {

        private final Spot spot;
        private final Chunk chunk;
        private final Entity[] entities;
        private final Changes<Piece> found;
        private int next;

        private Looking(@NotNull Spot spot, @NotNull Chunk chunk, @NotNull List<Piece> before) {
            this.spot = spot;
            this.chunk = chunk;
            this.found = new Changes<>(before);
            this.entities = chunk.getEntities();
        }
    }

    /** A chunk for which it is being worked out what the map shows. */
    private static final class Placing {

        private final Spot spot;
        private final List<Piece> pieces;
        private final Changes<Props.Placed> found;
        private int next;

        private Placing(@NotNull Spot spot, @NotNull List<Piece> pieces, @NotNull List<Props.Placed> before) {
            this.spot = spot;
            this.pieces = pieces;
            this.found = new Changes<>(before);
        }
    }

    private FurnitureMap(@NotNull PrettyMapPlugin plugin, @NotNull Path folder, @NotNull FurnitureSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.pack = new KeptPack(folder, plugin.getDataFolder().toPath().resolveSibling("Nexo/pack/pack.zip"));
        this.looks = new FurnitureLooks(this.notes, plugin.getLogger());
    }

    static @NotNull FurnitureMap start(@NotNull PrettyMapPlugin plugin, @NotNull Path folder, @NotNull FurnitureSettings settings) {
        FurnitureMap map = new FurnitureMap(plugin, folder, settings);
        try {
            Path kept = map.pack.open();
            if (kept != null) {
                plugin.usePack("nexo", kept);
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not read the copy of Nexo's resource pack.", ex);
        }
        plugin.getServer().getPluginManager().registerEvents(map, plugin);
        // Nexo may have been faster than this module
        map.renewPack();
        plugin.getServer().getWorlds().forEach(map::add);
        map.task = plugin.getServer().getScheduler().runTaskTimer(plugin, map::work, 1, 1);
        return map;
    }

    /** The furniture that stays keeps its place in memory, so only what changes is drawn again. */
    void use(@NotNull FurnitureSettings settings) {
        this.settings = settings;
        for (World world : this.plugin.getServer().getWorlds()) {
            WorldFurniture furniture = this.worlds.get(world);
            if (furniture == null) {
                add(world);
            } else if (!settings.showsIn(names(world))) {
                this.worlds.remove(world);
                this.almostReady.remove(world);
                this.plugin.showProps(world, null);
            } else {
                placeAll(world);
            }
        }
    }

    private static @NotNull List<String> names(@NotNull World world) {
        return List.of(world.getName(), world.getKey().toString());
    }

    private void add(@NotNull World world) {
        if (!this.settings.showsIn(names(world))) {
            return;
        }
        WorldFurniture furniture = new WorldFurniture(() -> onMain(() -> readFiles(world)));
        this.worlds.put(world, furniture);
        this.plugin.showProps(world, furniture);
    }

    private void onMain(@NotNull Runnable work) {
        if (this.plugin.isEnabled()) {
            this.plugin.getServer().getScheduler().runTask(this.plugin, work);
        }
    }

    private void readFiles(@NotNull World world) {
        WorldFurniture furniture = this.worlds.get(world);
        if (furniture == null) {
            return;
        }
        furniture.follow();
        Path folder = world.getWorldPath();
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> {
            FurnitureLooks.prepare();
            Map<ChunkPlace, List<Piece>> saved = SavedFurniture.read(folder, this.plugin.getLogger());
            onMain(() -> take(world, saved));
        });
    }

    private void take(@NotNull World world, @NotNull Map<ChunkPlace, List<Piece>> saved) {
        WorldFurniture furniture = this.worlds.get(world);
        if (furniture == null || this.task.isCancelled()) {
            return;
        }
        furniture.addSaved(saved);
        for (Chunk chunk : world.getLoadedChunks()) {
            this.toSee.add(new Spot(world, new ChunkPlace(chunk.getX(), chunk.getZ())));
        }
        this.almostReady.add(world);
        placeAll(world);
    }

    private void placeAll(@NotNull World world) {
        this.worlds.get(world).withPieces().forEach(chunk -> this.toPlace.add(new Spot(world, chunk)));
    }

    private void work() {
        this.tick++;
        long end = System.nanoTime() + WORK;
        goOnLooking(end);
        lookAtWatched(end);
        while (hasTimeToLook(end) && !this.toSee.isEmpty()) {
            look(this.toSee.remove(), end);
        }
        if (this.tick % TURN == 0 && hasTimeToLook(end)) {
            lookByTurns(end);
        }
        if (isNexoReady()) {
            placeSome(end);
        }
    }

    private void placeSome(long end) {
        while (System.nanoTime() < end && (this.placing != null || !this.toPlace.isEmpty())) {
            if (this.placing == null) {
                Spot next = this.toPlace.remove();
                WorldFurniture furniture = this.worlds.get(next.world);
                this.placing = furniture == null ? null : new Placing(next, furniture.pieces(next.chunk), furniture.placed(next.chunk));
            }
            goOnPlacing(end);
        }
        if (this.placing == null && this.toPlace.isEmpty() && this.looking == null && this.toSee.isEmpty() && !this.almostReady.isEmpty()) {
            this.almostReady.forEach(world -> this.worlds.get(world).setReady());
            this.almostReady.clear();
        }
    }

    /** Works out the rest of a chunk, or as much of it as there is time for. Most of that is asking how pieces look that were not there before. */
    private void goOnPlacing(long end) {
        Placing now = this.placing;
        if (now == null) {
            return;
        }
        while (now.next < now.pieces.size()) {
            Piece piece = now.pieces.get(now.next++);
            Look look = look(piece.values(), now.spot.world);
            if (look != null) {
                now.found.add(look.place(piece));
            }
            if (System.nanoTime() >= end && now.next < now.pieces.size()) {
                return;
            }
        }
        WorldFurniture furniture = this.worlds.get(now.spot.world);
        if (furniture != null) {
            furniture.place(now.spot.chunk, now.found);
        }
        this.placing = null;
    }

    /** Null for what is not to be shown, or not known to Nexo. */
    private @Nullable Look look(@NotNull Piece.Values values, @NotNull World world) {
        Look look = this.looks.of(values, world);
        return look == null || !this.settings.showsKind(look.kind()) ? null : look;
    }

    /** Nobody looks at two chunks at once: the next one waits until this one is done. */
    private boolean hasTimeToLook(long end) {
        return this.looking == null && System.nanoTime() < end;
    }

    private void lookAtWatched(long end) {
        if (this.watched.isEmpty()) {
            return;
        }
        List<Spot> due = this.watched.entrySet().stream().filter(each -> each.getValue().next <= this.tick)
                .map(Map.Entry::getKey).toList();
        for (Spot spot : due) {
            if (!hasTimeToLook(end)) {
                return;
            }
            look(spot, end);
            // Behind the others, in case there are more than can be looked at now
            Watch done = this.watched.remove(spot);
            if (done.last > this.tick) {
                this.watched.put(spot, new Watch(Math.min(this.tick + PAUSE, done.last), done.last));
            }
        }
    }

    private boolean isNexoReady() {
        if (!this.isNexoReady) {
            // Nexo makes a new list for each question, so it is asked only now and then
            this.isNexoReady = this.tick > PATIENCE || this.tick % PAUSE == 0 && NexoFurniture.furnitureIDs().length > 0;
        }
        return this.isNexoReady;
    }

    private void lookByTurns(long end) {
        if (this.turns.isEmpty()) {
            this.worlds.forEach((world, furniture) ->
                    furniture.withPieces().forEach(chunk -> this.turns.add(new Spot(world, chunk))));
        }
        // Most are not loaded, and passing over those costs next to nothing
        for (int left = 256; left > 0 && !this.turns.isEmpty(); left--) {
            if (look(this.turns.remove(), end)) {
                return;
            }
        }
    }

    /** Begins to look at what stands in a chunk now. Returns whether that can be done: only the server's memory counts here. */
    private boolean look(@NotNull Spot spot, long end) {
        WorldFurniture furniture = this.worlds.get(spot.world);
        if (furniture == null || !furniture.isFollowed() || !spot.world.isChunkLoaded(spot.chunk.x(), spot.chunk.z())) {
            return false;
        }
        Chunk chunk = spot.world.getChunkAt(spot.chunk.x(), spot.chunk.z());
        if (!chunk.isEntitiesLoaded()) {
            return false;
        }
        this.looking = new Looking(spot, chunk, furniture.pieces(spot.chunk));
        goOnLooking(end);
        return true;
    }

    /**
     * Looks at the rest of a chunk, or as much of it as there is time for. When that fails the map keeps all it has of it, as a piece that
     * nobody could read has not gone, and the chunk gets its turn again.
     */
    private void goOnLooking(long end) {
        Looking now = this.looking;
        if (now == null) {
            return;
        }
        try {
            if (look(now, end)) {
                this.looking = null;
            }
        } catch (RuntimeException | LinkageError ex) {
            this.looking = null;
            if (!this.lastProblem.equals(ex.toString())) {
                this.lastProblem = ex.toString();
                this.plugin.getLogger().log(Level.WARNING, "Could not look at the furniture of Nexo in a chunk. The old ones stay on the map.", ex);
            }
        }
    }

    /** Returns whether all of it was seen. */
    private boolean look(@NotNull Looking now, long end) {
        // When the whole chunk went meanwhile, all in it stays on the map
        boolean isThere = now.chunk.isLoaded() && now.chunk.isEntitiesLoaded();
        while (isThere && now.next < now.entities.length) {
            // One that went is told by an event, and then somebody looks here again
            if (now.entities[now.next++] instanceof ItemDisplay display && display.isValid() && isFurniture(display)) {
                now.found.add(piece(display));
            }
            if (System.nanoTime() >= end && now.next < now.entities.length) {
                return false;
            }
        }
        WorldFurniture furniture = this.worlds.get(now.spot.world);
        if (isThere && furniture != null && furniture.see(now.spot.chunk, now.found)) {
            this.toPlace.add(now.spot);
        }
        return true;
    }

    private static boolean isFurniture(@NotNull Entity entity) {
        return entity.getPersistentDataContainer().has(KEY);
    }

    private @NotNull Piece piece(@NotNull ItemDisplay entity) {
        Location place = entity.getLocation();
        Transformation own = entity.getTransformation();
        try {
            return new Piece(place.x(), place.y(), place.z(), place.getYaw(), place.getPitch(),
                    new Pose(own.getTranslation(), own.getLeftRotation(), own.getScale(), own.getRightRotation()),
                    this.notes.of(entity.getPersistentDataContainer()));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read what is noted on furniture", ex);
        }
    }

    /** @param near how many blocks around it may change as well */
    private void watch(@NotNull Location place, int near, int ticks) {
        World world = place.getWorld();
        int x = place.getBlockX();
        int z = place.getBlockZ();
        for (int chunkZ = z - near >> 4; chunkZ <= z + near >> 4; chunkZ++) {
            for (int chunkX = x - near >> 4; chunkX <= x + near >> 4; chunkX++) {
                watch(new Spot(world, new ChunkPlace(chunkX, chunkZ)), ticks);
            }
        }
    }

    private void watch(@NotNull Spot spot, int ticks) {
        WorldFurniture furniture = this.worlds.get(spot.world);
        if (furniture != null && furniture.isFollowed()) {
            this.watched.merge(spot, new Watch(this.tick + 1, this.tick + ticks), Watch::and);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdd(@NotNull EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof ItemDisplay && isFurniture(event.getEntity())) {
            watch(event.getEntity().getLocation(), 0, 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(@NotNull EntityRemoveFromWorldEvent event) {
        // When the whole chunk goes, nobody can look at it any more, and all in it stays on the map
        if (event.getEntity() instanceof ItemDisplay && isFurniture(event.getEntity())) {
            watch(event.getEntity().getLocation(), 0, 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(@NotNull EntitiesLoadEvent event) {
        WorldFurniture furniture = this.worlds.get(event.getWorld());
        ChunkPlace chunk = new ChunkPlace(event.getChunk().getX(), event.getChunk().getZ());
        if (furniture != null && furniture.withPieces().contains(chunk)) {
            watch(new Spot(event.getWorld(), chunk), 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(@NotNull NexoFurniturePlaceEvent event) {
        watch(event.getBaseEntity().getLocation(), NEAR, WATCH);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(@NotNull NexoFurnitureBreakEvent event) {
        watch(event.getBaseEntity().getLocation(), NEAR, WATCH);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(@NotNull NexoFurnitureInteractEvent event) {
        watch(event.getBaseEntity().getLocation(), NEAR, WATCH);
    }

    @EventHandler
    public void onItems(@NotNull NexoItemsLoadedEvent event) {
        onMain(this::readItems);
    }

    @EventHandler
    public void onMechanics(@NotNull NexoMechanicsRegisteredEvent event) {
        onMain(this::readItems);
    }

    private void readItems() {
        this.looks.forget();
        this.worlds.keySet().forEach(this::placeAll);
    }

    @EventHandler
    public void onPack(@NotNull NexoPackFinishedEvent event) {
        renewPack();
    }

    /** Any thread may call this. */
    private void renewPack() {
        if (!this.plugin.isEnabled()) {
            return;
        }
        this.plugin.getServer().getScheduler().runTaskAsynchronously(this.plugin, () -> {
            try {
                Path file = this.pack.renew();
                if (file != null) {
                    onMain(() -> {
                        if (!this.task.isCancelled()) {
                            this.plugin.usePack("nexo", file);
                        }
                    });
                }
            } catch (IOException ex) {
                this.plugin.getLogger().log(Level.FINE, "Nexo's resource pack cannot be read yet", ex);
            }
        });
    }

    /** Before the map hears of the world. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        add(event.getWorld());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(@NotNull WorldUnloadEvent event) {
        this.worlds.remove(event.getWorld());
        this.almostReady.remove(event.getWorld());
    }

    @Override
    public void close() {
        this.task.cancel();
        HandlerList.unregisterAll(this);
        this.worlds.keySet().forEach(world -> this.plugin.showProps(world, null));
        this.plugin.usePack("nexo", null);
    }
}
