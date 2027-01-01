package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.Sched;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.FreshSaves;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out what was built by looking at the loaded chunks, whoever did it and however. The thread of the map does all
 * of it; the main thread only says which chunks come and go.
 */
final class MemoryWatch implements WorldWatch.Watch, Listener {

    /** The server saves a chunk only after it is gone. Until then only its memory knows the last changes. */
    private static final long KEEP_AFTER_UNLOAD = 15_000;
    /** A chunk where nothing happened for a while is looked at in only one of so many rounds. */
    private static final int ROUNDS = 2;
    private static final long QUIET = 20_000;
    /** Packed blocks are kept this long after somebody needed them. */
    private static final long KEEP_PACKED = 10_000;

    private static final class Loaded {

        private final Object chunk;
        /** What each section was like when it was last looked at. Null while nobody has changed anything. */
        private long[] sums;
        private ChunkSection[] packed;
        private long[] packedSums;
        private long lastAsked;
        private long lastChange;
        /** Whether it was different from its file when it was last looked at. */
        private boolean wasUnsaved;
        private volatile long unloadedAt;

        private Loaded(@NotNull Object chunk) {
            this.chunk = chunk;
        }
    }

    private final Plugin plugin;
    private final World world;
    /** Main thread only. */
    private volatile MapArea area;
    private final ServerSections server;
    private final BlockNames names;
    private final DetailReader details;
    private final FreshSaves saves;
    private final Map<ChunkPlace, Loaded> chunks = new ConcurrentHashMap<>();
    private final Map<Object, String> nameOf = new IdentityHashMap<>();
    private int round;

    MemoryWatch(@NotNull Plugin plugin, @NotNull World world, @NotNull ServerSections server, @NotNull BlockNames names,
                @NotNull FreshSaves saves, @NotNull DetailReader details) {
        this.plugin = plugin;
        this.world = world;
        this.server = server;
        this.names = names;
        this.details = details;
        this.saves = saves;
    }

    @Override
    public void show(@NotNull MapArea area) {
        this.area = area;
        this.chunks.keySet().removeIf(chunk -> !area.mayShow(chunk.x(), chunk.z()));
        // Those that are there already
        for (Chunk chunk : this.world.getLoadedChunks()) {
            int x = chunk.getX();
            int z = chunk.getZ();
            if (area.mayShow(x, z)) {
                // Only the thread that owns a chunk may open it
                Sched.region(this.plugin, this.world, x, z, () -> {
                    if (this.world.isChunkLoaded(x, z)) {
                        add(this.world.getChunkAt(x, z));
                    }
                });
            }
        }
    }

    private void add(@NotNull Chunk chunk) {
        if (chunk.getWorld().equals(this.world) && this.area.mayShow(chunk.getX(), chunk.getZ())) {
            Object now = this.server.open(chunk);
            // What is known of one that was there before stays
            this.chunks.compute(new ChunkPlace(chunk.getX(), chunk.getZ()),
                    (place, before) -> before != null && before.unloadedAt == 0 && before.chunk == now ? before : new Loaded(now));
        }
    }

    @Override
    public void stop() {
        HandlerList.unregisterAll(this);
        this.details.stop();
        // They hold on to chunks of the server, and somebody may still hold on to this
        this.chunks.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(@NotNull ChunkLoadEvent event) {
        add(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(@NotNull ChunkUnloadEvent event) {
        if (event.getWorld().equals(this.world)) {
            Loaded loaded = this.chunks.get(new ChunkPlace(event.getChunk().getX(), event.getChunk().getZ()));
            if (loaded != null) {
                loaded.unloadedAt = System.currentTimeMillis();
            }
        }
    }

    @Override
    public @NotNull Collection<ChunkPlace> changed() {
        long now = System.currentTimeMillis();
        List<ChunkPlace> changed = new ArrayList<>();
        this.round++;
        this.saves.startRound(now);
        this.chunks.forEach((place, loaded) -> {
            if (loaded.unloadedAt != 0 && now - loaded.unloadedAt > KEEP_AFTER_UNLOAD) {
                this.chunks.remove(place, loaded);
                return;
            }
            if (loaded.packed != null && now - loaded.lastAsked > KEEP_PACKED) {
                loaded.packed = null;
            }
            // Built and saved since it was last looked at, it would otherwise look as if nothing had happened
            boolean isFresh = this.saves.isFresh(place);
            if (!isFresh && now - loaded.lastChange >= QUIET && (place.x() + 2 * place.z() + this.round) % ROUNDS != 0) {
                return;
            }
            // Once more after it was saved, as something may have been built just before that. From then on, it is as in
            // the file
            boolean isUnsaved = this.server.isUnsaved(loaded.chunk);
            if ((isUnsaved || loaded.wasUnsaved || isFresh) && isOther(loaded)) {
                loaded.lastChange = now;
                changed.add(place);
            }
            loaded.wasUnsaved = isUnsaved;
        });
        return changed;
    }

    private boolean isOther(@NotNull Loaded loaded) {
        long[] sums;
        try {
            sums = Arrays.stream(this.server.sections(loaded.chunk)).mapToLong(this.server::sum).toArray();
        } catch (IllegalStateException ex) {
            // It is being changed right now, so it is different
            loaded.sums = null;
            return true;
        }
        boolean isOther = !Arrays.equals(sums, loaded.sums);
        loaded.sums = sums;
        return isOther;
    }

    @Override
    public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) throws IOException {
        Loaded loaded = this.chunks.get(chunk);
        if (loaded == null) {
            return null;
        }
        try {
            return blocks(loaded);
        } catch (IllegalStateException ex) {
            // So that it is named as changed once more
            loaded.sums = null;
            throw new IOException("Chunk " + chunk + " changed while it was read", ex);
        }
    }

    @Override
    public boolean holds(@NotNull ChunkPlace chunk) {
        return this.chunks.containsKey(chunk);
    }

    private @NotNull List<ChunkSection> blocks(@NotNull Loaded loaded) {
        Object[] sections = this.server.sections(loaded.chunk);
        if (loaded.packed == null) {
            loaded.packed = new ChunkSection[sections.length];
            loaded.packedSums = new long[sections.length];
        }
        loaded.lastAsked = System.currentTimeMillis();
        int lowest = this.server.lowest(loaded.chunk);
        for (int i = 0; i < sections.length; i++) {
            long sum = this.server.sum(sections[i]);
            if (loaded.packed[i] == null || loaded.packedSums[i] != sum) {
                loaded.packed[i] = section(lowest + i, sections[i]);
                loaded.packedSums[i] = sum;
            }
        }
        return List.of(loaded.packed.clone());
    }

    private @NotNull ChunkSection section(int y, @NotNull Object section) {
        ServerSections.Packed packed = this.server.pack(section);
        String[] kinds = new String[packed.kinds().size()];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = this.nameOf.computeIfAbsent(packed.kinds().get(i), this::name);
        }
        return new ChunkSection(y, kinds, packed.data(), this.server.biomes(section));
    }

    /** The server writes its kinds of block as {@code Block{minecraft:lever}[face=wall,powered=false]}. */
    private @NotNull String name(@NotNull Object kind) {
        String text = kind.toString();
        int end = text.indexOf('}');
        return this.names.saved(text.substring(text.indexOf('{') + 1, end),
                end + 2 < text.length() ? text.substring(end + 2, text.length() - 1) : "");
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
