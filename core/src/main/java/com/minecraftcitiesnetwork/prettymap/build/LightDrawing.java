package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.LitSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.city.LampLight;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.LightFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out where lamps shine at night, in a world under an open sky. It reads chunks only from the files that the server has
 * saved: those of new land come from whoever reads them to draw them, as unpacking a chunk takes most of the time. All others it reads itself, and only while there is
 * nothing to draw: one region file after the other, a few chunks at a time. Then it packs its files smaller.
 */
final class LightDrawing {

    /** How often to look for chunks that were saved again. */
    private static final long LOOK_EVERY = 60_000;
    /** A change need not wait for longer than this and one chunk. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(8);
    /** On a huge world the list of files is long, so it is not written after each of them. */
    private static final long SAVE_EVERY = 10_000;
    private static final int KEPT = -1;
    /** Raise this when the same chunks are lit in another way. */
    private static final int STYLE = 1;
    private static final int REGION = 32;
    private static final int PATCH = Patch.SIZE / 16;
    private static final int CHUNK = 16;
    /** So many regions wait at most for the rest of their chunks. In a large city each takes up to 700 kB. */
    private static final int MOST_WAITING = 64;

    /** Which part of the world is on the map. */
    interface Shown {

        /** Another number for each other part of a patch. */
        int cut(int patchX, int patchZ);

        boolean holds(int blockX, int blockZ);
    }

    /**
     * What was found in a chunk that was read for something else.
     *
     * @param savedAt as it was known before the chunk was read
     * @param looks   which blocks light does not go through
     */
    record Found(int savedAt, @NotNull Looks looks, LampLight.@NotNull Lit lit) {

        /** For {@link RegionFolder#detailedChunk}. @param light null when nobody asked for lamps */
        static @Nullable Function<List<LitSection>, Found> with(@Nullable LampLight light, int savedAt) {
            return light == null ? null : sections -> new Found(savedAt, light.looks(), light.find(sections, (x, z) -> true));
        }
    }

    /** A region file that is just being read. The first number of its note is for what is on the map of it. */
    private static final class Work {

        private final ChunkPlace region;
        private final long touched;
        private final Deque<Integer> chunks = new ArrayDeque<>();
        private final int[] savedAt;
        private int[] note;
        private char[] cells;
        private byte[][][] bricks;

        private Work(@NotNull ChunkPlace region, long touched, int @NotNull [] savedAt) {
            this.region = region;
            this.touched = touched;
            this.savedAt = savedAt;
        }
    }

    private final RegionFolder regions;
    private final LightFiles files;
    private final Shown shown;
    private final Logger logger;
    private final Map<ChunkPlace, Set<ChunkLedger.Place>> patches = new HashMap<>();
    private final Map<ChunkPlace, Long> lastTouched = new HashMap<>();
    private final Deque<ChunkPlace> open = new ArrayDeque<>();
    /** Notes of regions that are not in the list of files yet, as nothing may count as done before that. */
    private final Map<ChunkPlace, int[]> unsaved = new HashMap<>();
    private final Comparator<ChunkPlace> fromTheMiddle;
    /** What others have found in regions that are not drawn to the end yet, by the place of the chunk in its file. */
    private final Map<ChunkPlace, Map<Integer, Found>> found = new LinkedHashMap<>();
    /** The notes of regions that are just being drawn, so that no chunk is looked at twice. Empty: nothing that counts. */
    private final Map<ChunkPlace, int[]> noted = new HashMap<>();
    private @Nullable LampLight light;
    private @Nullable Work work;
    private long lastLook = -LOOK_EVERY;
    private long lastSave;
    private boolean hasSaveFailed;

    /** @param patches all that may be on the map */
    LightDrawing(@NotNull Path regions, @NotNull Path folder, @NotNull List<ChunkLedger.Place> patches, @NotNull Shown shown,
                 @NotNull Logger logger) throws IOException {
        this.regions = new RegionFolder(regions);
        this.files = new LightFiles(folder);
        this.shown = shown;
        this.logger = logger;
        for (ChunkLedger.Place patch : patches) {
            this.patches.computeIfAbsent(new ChunkPlace(patch.x() * PATCH >> 5, patch.z() * PATCH >> 5), region -> new HashSet<>())
                    .add(patch);
        }
        IntSummaryStatistics x = this.patches.keySet().stream().mapToInt(ChunkPlace::x).summaryStatistics();
        IntSummaryStatistics z = this.patches.keySet().stream().mapToInt(ChunkPlace::z).summaryStatistics();
        this.fromTheMiddle = Comparator.comparingDouble(region -> Math.hypot(region.x() - (x.getMin() + x.getMax()) / 2.0,
                region.z() - (z.getMin() + z.getMax()) / 2.0));
    }

    void showLooks(@NotNull Looks looks) {
        this.light = new LampLight(looks);
        forgetFound();
    }

    private void forgetFound() {
        this.found.clear();
        this.noted.clear();
    }

    /** As {@link Sought.Lamps}. */
    @Nullable Looks looksFor(@NotNull ChunkPlace chunk, int savedAt) {
        ChunkPlace region = new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5);
        if (this.light == null || !this.patches.containsKey(region) || !isWhole(chunk)) {
            return null;
        }
        if (this.noted.size() > MOST_WAITING) {
            this.noted.clear();
        }
        int[] note = this.noted.computeIfAbsent(region, this::noteOf);
        return note.length > 0 && note[placeIn(chunk) + 1] == savedAt ? null : this.light.looks();
    }

    private static int placeIn(@NotNull ChunkPlace chunk) {
        return (chunk.z() & 31) * REGION + (chunk.x() & 31);
    }

    /** Parts of a patch are left to this thread, as no other may ask which. */
    private boolean isWhole(@NotNull ChunkPlace chunk) {
        int x = Math.floorDiv(chunk.x(), PATCH);
        int z = Math.floorDiv(chunk.z(), PATCH);
        return isOnMap(new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5), x, z) && this.shown.cut(x, z) == LandCut.WHOLE;
    }

    private int @NotNull [] noteOf(@NotNull ChunkPlace region) {
        try {
            int[] note = this.unsaved.containsKey(region) ? this.unsaved.get(region) : this.files.note(region.x(), region.z());
            return note != null && note.length == RegionFolder.CHUNKS + 1 && note[0] == cutOf(region) ? note : new int[0];
        } catch (IOException | RuntimeException ex) {
            return new int[0];
        }
    }

    /** Hears what others have found. */
    void take(@NotNull Map<ChunkPlace, Found> chunks) {
        chunks.forEach((chunk, one) -> {
            if (this.light != null && one.looks == this.light.looks() && isWhole(chunk)) {
                this.found.computeIfAbsent(new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5), region -> new HashMap<>()).put(placeIn(chunk), one);
            }
        });
    }

    /** Has to follow after a patch was drawn. Once that was the last one in its region, what was found there is written down. */
    void finish(@NotNull ChunkLedger.Place patch, @NotNull Predicate<ChunkLedger.Place> isDrawn, long now) {
        ChunkPlace region = new ChunkPlace(Math.floorDiv(patch.x() * PATCH, REGION), Math.floorDiv(patch.z() * PATCH, REGION));
        if (this.patches.get(region).stream().allMatch(isDrawn)) {
            write(region);
        } else if (this.found.size() > MOST_WAITING) {
            write(this.found.keySet().iterator().next());
        }
        if (!this.unsaved.isEmpty() && now - this.lastSave >= SAVE_EVERY) {
            this.lastSave = now;
            save();
        }
    }

    /** Chunks of which nothing was heard, such as those that the server has in memory, are read once there is nothing to draw. */
    private void write(@NotNull ChunkPlace region) {
        Map<Integer, Found> known = this.found.remove(region);
        this.noted.remove(region);
        if (known == null) {
            return;
        }
        if (this.work != null && this.work.region.equals(region)) {
            this.work = null;
        }
        try {
            Work all = start(region);
            if (all == null) {
                return;
            }
            boolean isNew = all.chunks.removeIf(chunk -> {
                Found one = known.get(chunk);
                if (one == null || one.savedAt != all.savedAt[chunk]) {
                    return false;
                }
                put(all, chunk, one.lit);
                return true;
            });
            if (isNew) {
                write(all);
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.FINE, "Will look for lamps in region " + region + " later", ex);
        } finally {
            close();
        }
    }

    /** Another part of the world is on the map now. */
    void lookAgain() {
        forgetFound();
        this.work = null;
        this.open.clear();
        this.lastTouched.clear();
        this.lastLook = -LOOK_EVERY;
    }

    /** Everything is worked out anew. What there is stays on show until then. */
    void redraw() {
        this.unsaved.clear();
        try {
            this.files.forgetNotes();
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not delete the old lights, so some lamps may stay wrong at night.", ex);
        }
        lookAgain();
    }

    /** Takes away the light of regions of which nothing is on the map any more. */
    void trim() throws IOException {
        for (int[] place : this.files.places()) {
            if (!this.patches.containsKey(new ChunkPlace(place[0], place[1]))) {
                this.files.remove(place[0], place[1]);
            }
        }
        this.files.saveList();
    }

    /** Goes on for a moment. Returns whether there was anything to do. */
    boolean goOn(long now) {
        if (this.light == null) {
            return false;
        }
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            look();
        }
        if (!this.found.isEmpty()) {
            // Of regions whose other patches could not be drawn
            write(this.found.keySet().iterator().next());
            return true;
        }
        boolean isIdle = this.work == null && this.open.isEmpty();
        if (!this.unsaved.isEmpty() && (isIdle && !this.hasSaveFailed || now - this.lastSave >= SAVE_EVERY)) {
            this.lastSave = now;
            save();
            return true;
        }
        if (isIdle) {
            return tidy(now);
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
            this.logger.log(Level.FINE, "Will look for lamps in region " + region + " again later", ex);
        } finally {
            close();
        }
        return true;
    }

    private boolean tidy(long now) {
        try {
            return this.files.tidy(now);
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not pack a file of the lamps again. It stays as it is.", ex);
            return true;
        }
    }

    /** Finds regions that were saved since they were read. New lamps come before land that nobody has seen lit yet. */
    private void look() {
        this.open.clear();
        this.patches.keySet().stream()
                .filter(region -> this.work == null || !region.equals(this.work.region))
                .filter(region -> touchedAt(region) != this.lastTouched.getOrDefault(region, 0L))
                .sorted(Comparator.<ChunkPlace, Boolean>comparing(region -> !this.lastTouched.containsKey(region))
                        .thenComparing(this.fromTheMiddle))
                .forEach(this.open::add);
    }

    /** First the list, then the notes: nothing counts as read that pages could not hear of. */
    private void save() {
        try {
            this.files.saveList();
            this.files.saveNotes(this.unsaved);
            this.unsaved.clear();
            this.hasSaveFailed = false;
        } catch (IOException ex) {
            this.hasSaveFailed = true;
            this.logger.log(Level.FINE, "Will save where lamps are again later", ex);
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
        Work work = new Work(region, touched, savedAt);
        int cut = cutOf(region);
        if (!goOnFrom(work, cut)) {
            work.note = new int[RegionFolder.CHUNKS + 1];
            work.note[0] = cut;
            work.cells = new char[LightFiles.WIDE * LightFiles.WIDE];
            work.bricks = new byte[LightFiles.CHUNKS][][];
            findChunks(work);
            keepWhatShines(work);
        }
        return work;
    }

    /** Lamps stay on show until somebody looks at their chunk again, which can take a while. Where nobody will, none may stay. */
    private void keepWhatShines(@NotNull Work work) {
        ChunkPlace region = work.region;
        try {
            char[] cells = this.files.cells(region.x(), region.z());
            byte[][][] bricks = this.files.bricks(region.x(), region.z());
            for (int chunk : work.chunks) {
                if (isWhole(new ChunkPlace(region.x() * REGION + chunk % REGION, region.z() * REGION + chunk / REGION))) {
                    // Not read, so even a chunk that is gone by then counts as another one
                    work.note[chunk + 1] = KEPT;
                    work.bricks[chunk] = bricks[chunk];
                    copy(cells, cornerOf(chunk), LightFiles.WIDE, work.cells, chunk);
                }
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.FINE, "Lamps in region " + region + " stay dark until they are found again, as a file is damaged", ex);
        }
    }

    /** Another number for each other part of a region. */
    private int cutOf(@NotNull ChunkPlace region) {
        int cut = STYLE;
        for (int i = 0; i < REGION * REGION / PATCH / PATCH; i++) {
            int x = region.x() * REGION / PATCH + i % (REGION / PATCH);
            int z = region.z() * REGION / PATCH + i / (REGION / PATCH);
            cut = cut * 31 + (isOnMap(region, x, z) ? this.shown.cut(x, z) : LandCut.NOTHING);
        }
        return cut;
    }

    /** Takes what is known of the region, so that only chunks that were saved since are read. Returns false when all have to be. */
    private boolean goOnFrom(@NotNull Work work, int cut) {
        int x = work.region.x();
        int z = work.region.z();
        try {
            work.note = this.unsaved.containsKey(work.region) ? this.unsaved.get(work.region).clone() : this.files.note(x, z);
            if (work.note == null || work.note.length != RegionFolder.CHUNKS + 1 || work.note[0] != cut) {
                return false;
            }
            findChunks(work);
            if (!work.chunks.isEmpty()) {
                work.cells = this.files.cells(x, z);
                work.bricks = this.files.bricks(x, z);
            }
            return true;
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.FINE, "Looks for all lamps in region " + work.region + " again, as a file is damaged", ex);
            return false;
        }
    }

    private void findChunks(@NotNull Work work) {
        work.chunks.clear();
        for (int i = 0; i < RegionFolder.CHUNKS; i++) {
            if (work.savedAt[i] != work.note[i + 1]
                    && isOnMap(work.region, Math.floorDiv(work.region.x() * REGION + i % REGION, PATCH),
                    Math.floorDiv(work.region.z() * REGION + i / REGION, PATCH))) {
                work.chunks.add(i);
            }
        }
    }

    private boolean isOnMap(@NotNull ChunkPlace region, int patchX, int patchZ) {
        return this.patches.get(region).contains(new ChunkLedger.Place(patchX, patchZ));
    }

    private void read(@NotNull Work work) throws IOException {
        long until = System.nanoTime() + AT_ONCE;
        while (!work.chunks.isEmpty()) {
            int chunk = work.chunks.poll();
            try {
                put(work, chunk, read(work.region, chunk));
            } catch (IOException | RuntimeException ex) {
                // It stays as it was until the file is saved again, or the next start
                this.logger.log(Level.FINE, "Could not look for lamps in chunk " + chunk + " of region " + work.region, ex);
            }
            if (System.nanoTime() - until >= 0 && !work.chunks.isEmpty()) {
                return;
            }
        }
        write(work);
        this.work = null;
    }

    private void write(@NotNull Work work) throws IOException {
        if (work.cells != null) {
            this.files.put(work.region.x(), work.region.z(), work.cells);
            this.files.putBricks(work.region.x(), work.region.z(), work.bricks);
            this.unsaved.put(work.region, work.note);
        }
        if (work.chunks.isEmpty()) {
            this.lastTouched.put(work.region, work.touched);
        }
    }

    /** Null when the chunk is not there, or not on the map. */
    private LampLight.@Nullable Lit read(@NotNull ChunkPlace region, int chunk) throws IOException {
        int x = region.x() * REGION + chunk % REGION;
        int z = region.z() * REGION + chunk / REGION;
        int cut = this.shown.cut(Math.floorDiv(x, PATCH), Math.floorDiv(z, PATCH));
        return cut == LandCut.NOTHING ? null : this.regions.litChunk(x, z, sections -> this.light.find(sections, (column, row) -> cut == LandCut.WHOLE
                || this.shown.holds(x * CHUNK + column, z * CHUNK + row)));
    }

    private static void put(@NotNull Work work, int chunk, LampLight.@Nullable Lit lit) {
        work.bricks[chunk] = lit == null ? null : lit.bricks();
        char[] cells = lit == null ? new char[LampLight.CELLS * LampLight.CELLS] : lit.cells();
        copy(cells, 0, LampLight.CELLS, work.cells, chunk);
        work.note[chunk + 1] = work.savedAt[chunk];
    }

    private static int cornerOf(int chunk) {
        return (chunk / REGION * LightFiles.WIDE + chunk % REGION) * LampLight.CELLS;
    }

    /** @param wide how many cells lie in each row of {@code from} */
    private static void copy(char @NotNull [] from, int corner, int wide, char @NotNull [] to, int chunk) {
        for (int row = 0; row < LampLight.CELLS; row++) {
            System.arraycopy(from, corner + row * wide, to, cornerOf(chunk) + row * LightFiles.WIDE, LampLight.CELLS);
        }
    }

    /** Gives back the memory that only reading needs. */
    void relax() {
        this.regions.relax();
        this.noted.clear();
    }

    void close() {
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
    }
}
