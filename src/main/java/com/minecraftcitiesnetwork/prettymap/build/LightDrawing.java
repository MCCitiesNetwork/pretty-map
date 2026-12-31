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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out where lamps shine at night, in a world under an open sky. It reads chunks only from the files that the server has
 * saved, and only while there is nothing to draw: one region file after the other, a few chunks at a time. Then it packs its files smaller.
 */
final class LightDrawing {

    /** How often to look for chunks that were saved again. */
    private static final long LOOK_EVERY = 60_000;
    /** A change need not wait for longer than this and one chunk. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(8);
    /** On a huge world the list of files is long, so it is not written after each of them. */
    private static final long SAVE_EVERY = 10_000;
    /** Raise this when the same chunks are lit in another way. */
    private static final int STYLE = 1;
    private static final int REGION = 32;
    private static final int PATCH = Patch.SIZE / 16;
    private static final int CHUNK = 16;

    /** Which part of the world is on the map. */
    interface Shown {

        /** Another number for each other part of a patch. */
        int cut(int patchX, int patchZ);

        boolean holds(int blockX, int blockZ);
    }

    /** A region file that is just being read. The first number of its note is for what is on the map of it. */
    private static final class Work {

        private final ChunkPlace region;
        private final long touched;
        private final Deque<Integer> chunks = new ArrayDeque<>();
        private final int[] savedAt;
        private int[] note;
        private char[] cells;
        private byte[][] boxes;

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
    }

    /** Another part of the world is on the map now. */
    void lookAgain() {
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
            this.logger.log(Level.WARNING, "Some lamps will stay as they are on the map at night", ex);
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
        int cut = STYLE;
        for (int i = 0; i < REGION * REGION / PATCH / PATCH; i++) {
            int x = region.x() * REGION / PATCH + i % (REGION / PATCH);
            int z = region.z() * REGION / PATCH + i / (REGION / PATCH);
            cut = cut * 31 + (isOnMap(region, x, z) ? this.shown.cut(x, z) : LandCut.NOTHING);
        }
        if (!goOnFrom(work, cut)) {
            work.note = new int[RegionFolder.CHUNKS + 1];
            work.note[0] = cut;
            work.cells = new char[LightFiles.WIDE * LightFiles.WIDE];
            work.boxes = new byte[LightFiles.CHUNKS][];
            findChunks(work);
        }
        return work;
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
                work.boxes = this.files.boxes(x, z);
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
                read(work, chunk);
                work.note[chunk + 1] = work.savedAt[chunk];
            } catch (IOException | RuntimeException ex) {
                // It stays as it was until the file is saved again, or the next start
                this.logger.log(Level.FINE, "Could not look for lamps in chunk " + chunk + " of region " + work.region, ex);
            }
            if (System.nanoTime() - until >= 0 && !work.chunks.isEmpty()) {
                return;
            }
        }
        if (work.cells != null) {
            this.files.put(work.region.x(), work.region.z(), work.cells);
            this.files.putBoxes(work.region.x(), work.region.z(), work.boxes);
            this.unsaved.put(work.region, work.note);
        }
        this.lastTouched.put(work.region, work.touched);
        this.work = null;
    }

    private void read(@NotNull Work work, int chunk) throws IOException {
        int x = work.region.x() * REGION + chunk % REGION;
        int z = work.region.z() * REGION + chunk / REGION;
        int cut = this.shown.cut(Math.floorDiv(x, PATCH), Math.floorDiv(z, PATCH));
        List<LitSection> sections = cut == LandCut.NOTHING ? null : this.regions.litChunk(x, z);
        char[] cells = new char[LampLight.CELLS * LampLight.CELLS];
        byte[] boxes = null;
        if (sections != null) {
            LampLight.Lit lit = this.light.find(sections, (column, row) -> cut == LandCut.WHOLE
                    || this.shown.holds(x * CHUNK + column, z * CHUNK + row));
            cells = lit.cells();
            boxes = lit.boxes();
        }
        work.boxes[chunk] = boxes;
        int corner = (chunk / REGION * LightFiles.WIDE + chunk % REGION) * LampLight.CELLS;
        for (int row = 0; row < LampLight.CELLS; row++) {
            System.arraycopy(cells, row * LampLight.CELLS, work.cells, corner + row * LightFiles.WIDE, LampLight.CELLS);
        }
    }

    /** Gives back the memory that only reading needs. */
    void relax() {
        this.regions.relax();
    }

    void close() {
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
    }
}
