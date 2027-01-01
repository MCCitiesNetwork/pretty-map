package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.Sched;
import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out what was built with nothing but Bukkit's events, for servers whose memory cannot be read. No event tells
 * about commands and most plugins, so it also copies one loaded chunk after the other. Copying is the main thread's
 * work, or on Folia that of the thread that owns the chunk, and each tick gets only a little time for it.
 */
final class EventWatch implements WorldWatch.Watch, Listener, Runnable {

    private static final int TICKS_BETWEEN = 10;
    private static final long NANOS_PER_TICK = 150_000;

    private final Plugin plugin;
    private final World world;
    private volatile MapArea area;
    private final BlockNames names;
    private final DetailReader details;
    /** Where something happened, and in which tick. Events come from every thread that owns land, so whoever uses it or the tick locks it. */
    private final Map<ChunkPlace, Integer> marked = new LinkedHashMap<>();
    /** Main thread only. */
    private final Deque<ChunkPlace> round = new ArrayDeque<>();
    private int tick;
    private ScheduledTask task;
    private final Pace pace = new Pace(NANOS_PER_TICK);

    private final ChunkCopies<ChunkSnapshot> copies = new ChunkCopies<>(this::sections);
    private final Map<BlockData, String> nameOf = new HashMap<>();
    private final SectionPacker packer = new SectionPacker();

    EventWatch(@NotNull Plugin plugin, @NotNull World world, @NotNull BlockNames names, @NotNull DetailReader details) {
        this.plugin = plugin;
        this.world = world;
        this.names = names;
        this.details = details;
    }

    void runBy(@NotNull ScheduledTask task) {
        this.task = task;
    }

    @Override
    public void show(@NotNull MapArea area) {
        this.area = area;
    }

    @Override
    public void stop() {
        HandlerList.unregisterAll(this);
        this.details.stop();
        this.task.cancel();
    }

    private void mark(@NotNull Block block) {
        int x = block.getX() >> 4;
        int z = block.getZ() >> 4;
        if (block.getWorld().equals(this.world) && this.area.mayShow(x, z)) {
            synchronized (this.marked) {
                this.marked.putIfAbsent(new ChunkPlace(x, z), this.tick);
            }
        }
    }

    private void mark(@NotNull Collection<Block> blocks) {
        blocks.forEach(this::mark);
    }

    @Override
    public void run() {
        int left = this.pace.next();
        List<ChunkPlace> due = new ArrayList<>();
        synchronized (this.marked) {
            this.tick++;
            Iterator<Map.Entry<ChunkPlace, Integer>> next = this.marked.entrySet().iterator();
            while (next.hasNext() && due.size() < left) {
                Map.Entry<ChunkPlace, Integer> entry = next.next();
                if (this.tick - entry.getValue() < TICKS_BETWEEN) {
                    break;
                }
                next.remove();
                due.add(entry.getKey());
            }
        }
        due.forEach(this::copy);
        if (this.round.isEmpty() && this.tick % TICKS_BETWEEN == 0) {
            for (Chunk chunk : this.world.getLoadedChunks()) {
                if (this.area.mayShow(chunk.getX(), chunk.getZ())) {
                    this.round.add(new ChunkPlace(chunk.getX(), chunk.getZ()));
                }
            }
        }
        if (!this.round.isEmpty() && due.size() < left) {
            copy(this.round.remove());
        }
    }

    private void copy(@NotNull ChunkPlace place) {
        Sched.region(this.plugin, this.world, place.x(), place.z(), () -> this.pace.run(() -> {
            if (this.world.isChunkLoaded(place.x(), place.z())) {
                this.copies.add(place, this.world.getChunkAt(place.x(), place.z()).getChunkSnapshot(false, true, false));
            }
        }));
    }

    @Override
    public @NotNull Collection<ChunkPlace> changed() {
        return this.copies.read();
    }

    @Override
    public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
        return this.copies.blocks(chunk);
    }

    @Override
    public boolean holds(@NotNull ChunkPlace chunk) {
        return this.copies.blocks(chunk) != null;
    }

    private @NotNull List<ChunkSection> sections(@NotNull ChunkSnapshot copy) {
        List<ChunkSection> sections = new ArrayList<>();
        for (int y = this.world.getMinHeight(); y < this.world.getMaxHeight(); y += 16) {
            for (int i = 0; i < 4096; i++) {
                BlockData data = copy.getBlockData(i & 15, y + (i >> 8), i >> 4 & 15);
                this.packer.add(this.nameOf.computeIfAbsent(data, this::name));
            }
            sections.add(this.packer.take(y >> 4, biomes(copy, y)));
        }
        return sections;
    }

    private static @NotNull Biomes biomes(@NotNull ChunkSnapshot copy, int bottom) {
        String[] names = new String[64];
        for (int i = 0; i < names.length; i++) {
            names[i] = copy.getBiome((i & 3) * 4, bottom + (i >> 4) * 4, (i >> 2 & 3) * 4).getKey().toString();
        }
        return Biomes.of(names);
    }

    private @NotNull String name(@NotNull BlockData data) {
        String text = data.getAsString(false);
        int from = text.indexOf('[');
        return from < 0 ? text : this.names.saved(text.substring(0, from), text.substring(from + 1, text.length() - 1));
    }

    /** From here on the file knows best. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(@NotNull ChunkUnloadEvent event) {
        if (event.getWorld().equals(this.world)) {
            ChunkPlace place = new ChunkPlace(event.getChunk().getX(), event.getChunk().getZ());
            synchronized (this.marked) {
                this.marked.remove(place);
            }
            this.copies.forget(place);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(@NotNull BlockPlaceEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(@NotNull BlockBreakEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(@NotNull BlockBurnEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(@NotNull BlockExplodeEvent event) {
        mark(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(@NotNull EntityExplodeEvent event) {
        mark(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(@NotNull BlockFadeEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(@NotNull BlockGrowEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(@NotNull BlockFormEvent event) {
        mark(event.getBlock());
    }

    /** Fire, grass and vines. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(@NotNull BlockSpreadEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(@NotNull BlockFromToEvent event) {
        mark(event.getToBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(@NotNull BlockFertilizeEvent event) {
        event.getBlocks().stream().map(BlockState::getBlock).forEach(this::mark);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTree(@NotNull StructureGrowEvent event) {
        event.getBlocks().stream().map(BlockState::getBlock).forEach(this::mark);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPush(@NotNull BlockPistonExtendEvent event) {
        mark(event.getBlock());
        event.getBlocks().forEach(block -> mark(block.getRelative(event.getDirection())));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPull(@NotNull BlockPistonRetractEvent event) {
        mark(event.getBlock());
        mark(event.getBlocks());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDecay(@NotNull LeavesDecayEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSponge(@NotNull SpongeAbsorbEvent event) {
        event.getBlocks().stream().map(BlockState::getBlock).forEach(this::mark);
    }

    /** Falling sand, sheep that eat grass, endermen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntity(@NotNull EntityChangeBlockEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucket(@NotNull PlayerBucketEmptyEvent event) {
        mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucket(@NotNull PlayerBucketFillEvent event) {
        mark(event.getBlock());
    }

    @Override
    public void seekDetails(@NotNull Set<BlockDetail.Kind> kinds) {
        this.details.seek(kinds);
    }

    @Override
    public void askForDetails(@NotNull ChunkPlace chunk) {
        this.details.ask(chunk);
    }

    @Override
    public @NotNull Map<ChunkPlace, List<BlockDetail>> details() {
        return this.details.take();
    }

    @Override
    public void askForEntities(@NotNull ChunkPlace chunk) {
        this.details.entities().ask(chunk);
    }

    @Override
    public @NotNull Map<ChunkPlace, List<Entity>> entities() {
        return this.details.entities().take();
    }

    @Override
    public @NotNull Map<Integer, Painted> maps() {
        return this.details.entities().takeMaps();
    }

    @Override
    public @NotNull Map<String, String> paintings() {
        return this.details.entities().paintings();
    }
}
