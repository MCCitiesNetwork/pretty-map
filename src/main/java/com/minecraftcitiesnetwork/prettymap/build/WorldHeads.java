package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.PlacedHead;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.HeadNotes;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows whose heads stand in a world. It reads that out of the region files, a few chunks at a time while there is nothing to draw,
 * and hears from the server of what is built meanwhile. Only the thread of {@link MapWorker} may use it.
 */
final class WorldHeads {

    /** How often to look for chunks that were saved again, and whether a skin may be asked for once more. */
    private static final long LOOK_EVERY = 60_000;
    /** A change need not wait for longer than this and one chunk. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(8);
    private static final long SAVE_EVERY = 10_000;
    private static final int REGION = 32;
    private static final int PATCH = Patch.SIZE / 16;
    private static final int SECOND = 1000;

    /** A region file that is just being read. */
    private static final class Work {

        private final ChunkPlace region;
        private final long touched;
        private final int[] savedAt;
        private final Deque<Integer> chunks = new ArrayDeque<>();
        private final int readAt;
        private boolean isWhole = true;

        private Work(@NotNull ChunkPlace region, long touched, int @NotNull [] savedAt, int readAt) {
            this.region = region;
            this.touched = touched;
            this.savedAt = savedAt;
            this.readAt = readAt;
        }
    }

    /** Up to when a region was read, and for which part of it. */
    private record Read(int area, int at) {
    }

    private final RegionFolder regions;
    private final HeadNotes notes;
    private final HeadSkins skins;
    private final Logger logger;
    /** The patches on the map in each region, as a set of bits: which ones, row by row. */
    private final Map<ChunkPlace, Long> patches = new TreeMap<>(Comparator.comparingInt(ChunkPlace::z).thenComparingInt(ChunkPlace::x));
    private final Map<ChunkPlace, List<PlacedHead>> heads = new HashMap<>();
    private final Map<ChunkPlace, Read> read = new HashMap<>();
    /** When the server told of a chunk, in seconds. What was saved before that knows less. */
    private final Map<ChunkPlace, Integer> toldAt = new HashMap<>();
    private final Map<ChunkPlace, Long> lastTouched = new HashMap<>();
    private final Deque<ChunkPlace> open = new ArrayDeque<>();
    private final Set<ChunkPlace> unsaved = new HashSet<>();
    /** Chunks whose heads are others than the map was told. */
    private final Set<ChunkPlace> changed = new HashSet<>();
    /** Chunks with a head whose skin is not here. */
    private final Set<ChunkPlace> incomplete = new HashSet<>();
    private @Nullable Work work;
    private long lastLook = -LOOK_EVERY;
    private long lastSave;
    private long lastTry;
    private int news = -1;

    /** @param patches all that may be on the map */
    WorldHeads(@NotNull Path regions, @NotNull Path folder, @NotNull List<ChunkLedger.Place> patches, @NotNull HeadSkins skins,
               @NotNull Logger logger) throws IOException {
        this.regions = new RegionFolder(regions);
        this.notes = new HeadNotes(folder);
        this.skins = skins;
        this.logger = logger;
        for (ChunkLedger.Place patch : patches) {
            this.patches.merge(new ChunkPlace(patch.x() * PATCH >> 5, patch.z() * PATCH >> 5), bit(patch.x(), patch.z()), (a, b) -> a | b);
        }
        this.notes.read(logger).forEach((region, note) -> {
            // Another part of the region is on the map now: then it is read as a whole again
            if (this.patches.containsKey(region) && note.area() == areaOf(region)) {
                this.read.put(region, new Read(note.area(), note.readAt()));
                for (PlacedHead head : note.heads()) {
                    this.heads.computeIfAbsent(new ChunkPlace(head.x() >> 4, head.z() >> 4), chunk -> new ArrayList<>()).add(head);
                }
            }
        });
        this.incomplete.addAll(this.heads.keySet());
    }

    private static long bit(int patchX, int patchZ) {
        int across = REGION / PATCH;
        return 1L << (Math.floorMod(patchZ, across) * across + Math.floorMod(patchX, across));
    }

    private int areaOf(@NotNull ChunkPlace region) {
        return Long.hashCode(this.patches.get(region));
    }

    private boolean isOnMap(@NotNull ChunkPlace chunk) {
        Long there = this.patches.get(new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5));
        return there != null && (there & bit(Math.floorDiv(chunk.x(), PATCH), Math.floorDiv(chunk.z(), PATCH))) != 0;
    }

    boolean holds(@NotNull ChunkPlace chunk) {
        return this.heads.containsKey(chunk);
    }

    @NotNull Collection<ChunkPlace> chunks() {
        return this.heads.keySet();
    }

    /** The heads in a chunk whose skins are here, with the numbers of those. */
    @NotNull Map<PlacedHead, Integer> in(@NotNull ChunkPlace chunk) {
        Map<PlacedHead, Integer> all = new HashMap<>();
        for (PlacedHead head : this.heads.getOrDefault(chunk, List.of())) {
            Integer number = this.skins.number(head.skin());
            if (number != null) {
                all.put(head, number);
            }
        }
        return all;
    }

    /** The server says which heads stand in chunks right now. */
    void hear(@NotNull Map<ChunkPlace, List<PlacedHead>> told, long now) {
        told.forEach((chunk, all) -> {
            if (isOnMap(chunk)) {
                this.toldAt.put(chunk, (int) (now / SECOND));
                set(chunk, all);
            }
        });
    }

    private void set(@NotNull ChunkPlace chunk, @NotNull List<PlacedHead> all) {
        List<PlacedHead> before = this.heads.getOrDefault(chunk, List.of());
        if (before.size() == all.size() && new HashSet<>(before).equals(new HashSet<>(all))) {
            return;
        }
        if (all.isEmpty()) {
            this.heads.remove(chunk);
        } else {
            this.heads.put(chunk, List.copyOf(all));
        }
        this.changed.add(chunk);
        this.unsaved.add(new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5));
    }

    /** The chunks that show other heads since this was last asked. One waits until all its skins have come or cannot be had. */
    @NotNull Collection<ChunkPlace> changed(long now) {
        int news = this.skins.news();
        if (news != this.news || now - this.lastTry >= LOOK_EVERY) {
            this.news = news;
            this.lastTry = now;
            this.changed.addAll(this.incomplete);
        }
        List<ChunkPlace> ready = new ArrayList<>();
        for (ChunkPlace chunk : this.changed) {
            int missing = 0;
            boolean isComing = false;
            for (PlacedHead head : this.heads.getOrDefault(chunk, List.of())) {
                if (this.skins.number(head.skin()) == null) {
                    missing++;
                    isComing |= this.skins.isComing(head.skin());
                }
            }
            if (missing > 0) {
                this.incomplete.add(chunk);
            } else {
                this.incomplete.remove(chunk);
            }
            if (!isComing) {
                ready.add(chunk);
            }
        }
        // Those that still wait are in the other list
        this.changed.clear();
        return ready;
    }

    /** Goes on for a moment. Returns whether there was anything to do. */
    boolean goOn(long now) {
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            look();
        }
        boolean isIdle = this.work == null && this.open.isEmpty();
        if (!this.unsaved.isEmpty() && now - this.lastSave >= SAVE_EVERY) {
            save(now);
            return true;
        }
        if (isIdle) {
            return false;
        }
        ChunkPlace region = this.work == null ? this.open.poll() : this.work.region;
        try {
            if (this.work == null) {
                this.work = start(region);
            }
            if (this.work != null) {
                read(this.work);
            }
        } catch (IOException | RuntimeException ex) {
            // The next look finds it again
            this.work = null;
            this.logger.log(Level.FINE, "Will look for heads in region " + region + " again later", ex);
        } finally {
            letGoOfFiles();
        }
        return true;
    }

    private void look() {
        this.open.clear();
        for (ChunkPlace region : this.patches.keySet()) {
            if ((this.work == null || !region.equals(this.work.region)) && touchedAt(region) != this.lastTouched.getOrDefault(region, 0L)) {
                this.open.add(region);
            }
        }
    }

    /** 0 when there is no such file. */
    private long touchedAt(@NotNull ChunkPlace region) {
        return this.regions.file(region.x(), region.z()).toFile().lastModified();
    }

    private @Nullable Work start(@NotNull ChunkPlace region) throws IOException {
        // Before the file is read, so that whatever is saved meanwhile counts as new
        long touched = touchedAt(region);
        int[] savedAt = this.regions.savedAt(region.x(), region.z());
        if (savedAt == null) {
            return null;
        }
        int newest = 0;
        for (int saved : savedAt) {
            newest = Math.max(newest, saved);
        }
        Read before = this.read.get(region);
        // One that is older than it was comes from a backup
        int from = before == null || newest < before.at ? 0 : before.at;
        Work work = new Work(region, touched, savedAt, newest);
        for (int i = 0; i < savedAt.length; i++) {
            // Another chunk may have been saved in the same second, but after the file was read
            if (savedAt[i] != 0 && savedAt[i] >= from && isOnMap(chunkOf(region, i))) {
                work.chunks.add(i);
            }
        }
        return work;
    }

    private static @NotNull ChunkPlace chunkOf(@NotNull ChunkPlace region, int place) {
        return new ChunkPlace(region.x() * REGION + place % REGION, region.z() * REGION + place / REGION);
    }

    private void read(@NotNull Work work) {
        long until = System.nanoTime() + AT_ONCE;
        while (!work.chunks.isEmpty()) {
            int place = work.chunks.poll();
            ChunkPlace chunk = chunkOf(work.region, place);
            if (work.savedAt[place] < this.toldAt.getOrDefault(chunk, 0)) {
                continue;
            }
            try {
                List<PlacedHead> all = this.regions.heads(chunk.x(), chunk.z());
                set(chunk, all == null ? List.of() : all);
                this.toldAt.remove(chunk);
            } catch (IOException | RuntimeException ex) {
                // It stays as it was until the file is saved again, or the next start
                work.isWhole = false;
                this.logger.log(Level.FINE, "Could not look for heads in chunk " + chunk, ex);
            }
            if (System.nanoTime() - until >= 0 && !work.chunks.isEmpty()) {
                return;
            }
        }
        if (work.isWhole) {
            this.read.put(work.region, new Read(areaOf(work.region), work.readAt));
            this.unsaved.add(work.region);
        }
        this.lastTouched.put(work.region, work.touched);
        this.work = null;
    }

    /** Writes down what is only in memory. */
    void save(long now) {
        this.lastSave = now;
        if (this.unsaved.isEmpty()) {
            return;
        }
        Map<ChunkPlace, List<PlacedHead>> all = new HashMap<>();
        this.unsaved.forEach(region -> all.put(region, new ArrayList<>()));
        this.heads.forEach((chunk, some) -> {
            List<PlacedHead> of = all.get(new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5));
            if (of != null) {
                of.addAll(some);
            }
        });
        Map<ChunkPlace, HeadNotes.Note> fresh = new HashMap<>();
        all.forEach((region, some) -> {
            // Without a time everything is read again
            Read read = this.read.getOrDefault(region, new Read(areaOf(region), 0));
            fresh.put(region, new HeadNotes.Note(read.area, read.at, some));
        });
        try {
            this.notes.write(fresh);
            this.unsaved.clear();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Will save whose heads stand where again later", ex);
        }
    }

    void close(long now) {
        save(now);
        letGoOfFiles();
    }

    private void letGoOfFiles() {
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
    }
}
