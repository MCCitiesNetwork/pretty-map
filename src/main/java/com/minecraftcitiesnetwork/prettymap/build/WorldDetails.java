package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.DetailSource;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows which blocks of a world have a look of their own, such as heads of players and banners. It reads that out of the region files,
 * a few chunks at a time while there is nothing to draw, and hears from the server of what is built meanwhile. Only the thread of
 * {@link MapWorker} may use it.
 */
final class WorldDetails {

    /** How often to look for chunks that were saved again, and whether a skin may be asked for once more. */
    private static final long LOOK_EVERY = 60_000;
    /** A change need not wait for longer than this and one chunk. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(8);
    private static final long SAVE_EVERY = 10_000;
    /** A skin that has come shows after this at the latest, however slowly the others of its patch come. */
    private static final long LONGEST_WAIT = 30_000;
    private static final int REGION = 32;
    /** So many regions stay unpacked. Each takes about 0.2 milliseconds, and those that are drawn one after another lie next to each other. */
    private static final int UNPACKED = 16;
    private static final int PATCH = Patch.SIZE / 16;
    private static final int SECOND = 1000;
    /** Makes numbers that are next to each other very different ones. */
    private static final int SPREAD = 0x9e3779b9;
    /** One region after the other, and in each one patch after the other. */
    private static final Comparator<ChunkPlace> BY_PATCH = Comparator.<ChunkPlace>comparingInt(chunk -> chunk.z() >> 5).thenComparingInt(chunk -> chunk.x() >> 5)
            .thenComparingInt(chunk -> Math.floorDiv(chunk.z(), PATCH))
            .thenComparingInt(chunk -> Math.floorDiv(chunk.x(), PATCH));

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

    /**
     * What somebody found in a chunk who had to read it anyway.
     *
     * @param savedAt when the chunk was saved, in seconds
     * @param readAt  when it was read
     */
    record Found(int savedAt, int readAt, @NotNull List<BlockDetail> details) {

        /** @param chunk null when there is none */
        static @Nullable Found in(RegionFolder.@Nullable Detailed chunk, int savedAt, int readAt) {
            return chunk == null || chunk.details() == null ? null : new Found(savedAt, readAt, chunk.details());
        }
    }

    /**
     * The chunks of a region that need not be read for this, unless they were saved again since then.
     *
     * @param since when the first of them was read, in seconds
     */
    private record Known(int since, @NotNull BitSet chunks) {
    }

    /** Up to when a region was read, and for which part of it. */
    private record Read(int area, int at) {
    }

    private final DetailSource regions;
    private final DetailNotes notes;
    private final HeadSkins skins;
    private final MapPictures maps;
    private final SignTexts signs;
    private final DisplayTexts texts;
    private final Logger logger;
    /** The patches on the map in each region, as a set of bits: which ones, row by row. */
    private final Map<ChunkPlace, Long> patches = new TreeMap<>(Comparator.comparingInt(ChunkPlace::z).thenComparingInt(ChunkPlace::x));
    /**
     * What is known of some regions, by chunk: of those that are not noted yet, and those that somebody asked for last. A city of 18 km has a million of such
     * blocks, so of all others there are only the notes, which are packed.
     */
    private final Map<ChunkPlace, Map<ChunkPlace, List<BlockDetail>>> details = new LinkedHashMap<>(16, .75f, true);
    /** The chunks with a head, and the numbers of the maps in each with some, so that nobody has to unpack everything for them. */
    private final Set<ChunkPlace> heads = new HashSet<>();
    private final Map<ChunkPlace, Set<Integer>> framed = new HashMap<>();
    private final Map<ChunkPlace, Read> read = new HashMap<>();
    private final Map<ChunkPlace, Known> known = new HashMap<>();
    /** When the server told of a chunk, in seconds. What was saved before that knows less. */
    private final Map<ChunkPlace, Integer> toldAt = new HashMap<>();
    /** Chunks that are known only as the server told of them, maybe before the last start. When it was killed, it may have lost that. */
    private final Set<ChunkPlace> ahead = new HashSet<>();
    private final Map<ChunkPlace, Long> lastTouched = new HashMap<>();
    private final Deque<ChunkPlace> open = new ArrayDeque<>();
    private final Set<ChunkPlace> unsaved = new HashSet<>();
    /** Chunks with something else in them than the map was told. */
    private final Set<ChunkPlace> changed = new HashSet<>();
    /** Chunks with heads whose skins are not here, and what those look like. */
    private final Map<ChunkPlace, List<String>> incomplete = new HashMap<>();
    /** Chunks with heads that nobody has asked for the skins of since the start, or since the owner wants them. */
    private final Set<ChunkPlace> unasked = new HashSet<>();
    /** When the first skins of a patch came whose others are still on their way. */
    private final Map<ChunkLedger.Place, Long> since = new HashMap<>();
    /** What to look for. Null before anybody said so. */
    private @Nullable Set<BlockDetail.Kind> sought;
    private @Nullable Work work;
    /** Whether nothing of what was noted before may be left in the file. */
    private boolean isToForget;
    private long lastLook = -LOOK_EVERY;
    private long lastSave;
    private long lastTry;
    private int news = -1;
    private int newsOfMaps = -1;

    /**
     * @param regions where the blocks of the world lie
     * @param source  what to read
     * @param patches all that may be on the map
     */
    WorldDetails(@NotNull Path regions, @NotNull DetailSource source, @NotNull DetailNotes notes, @NotNull List<ChunkLedger.Place> patches,
                 @NotNull HeadSkins skins, @NotNull MapPictures maps, @NotNull Logger logger) throws IOException {
        this.regions = source;
        this.notes = notes;
        this.skins = skins;
        this.maps = maps;
        this.signs = new SignTexts(regions, this.notes.salt());
        this.texts = new DisplayTexts(regions, this.notes.salt());
        this.logger = logger;
        for (ChunkLedger.Place patch : patches) {
            this.patches.merge(new ChunkPlace(patch.x() * PATCH >> 5, patch.z() * PATCH >> 5), bit(patch.x(), patch.z()), (a, b) -> a | b);
        }
        dropOthers();
        for (ChunkPlace region : this.notes.regions()) {
            DetailNotes.Note note = this.patches.containsKey(region) ? this.notes.read(region, logger) : null;
            if (note != null) {
                this.read.put(region, new Read(note.area(), note.readAt()));
                byChunk(note).forEach(this::remember);
                note.ahead().stream().mapToObj(place -> chunkOf(region, place)).filter(this::isOnMap).forEach(this.ahead::add);
            }
        }
        lookAgain();
    }

    /** The map may have been larger, or had another middle. Nobody would look at those regions again, or take out of their notes what the owner does not want any more. */
    private void dropOthers() {
        try {
            this.notes.remove(this.notes.regions().stream().filter(region -> !this.patches.containsKey(region)).toList());
        } catch (IOException ex) {
            // The next start tries it again
            this.logger.log(Level.FINE, "Could not take land outside the map out of the notes", ex);
        }
    }

    /** What is known of a region, by chunk. */
    private @NotNull Map<ChunkPlace, List<BlockDetail>> detailsOf(@NotNull ChunkPlace region) {
        Map<ChunkPlace, List<BlockDetail>> all = this.details.get(region);
        if (all == null) {
            // What is not noted yet is nowhere else
            this.details.keySet().stream().filter(other -> !this.unsaved.contains(other)).limit(Math.max(0, this.details.size() + 1 - UNPACKED)).toList().forEach(this.details::remove);
            DetailNotes.Note note = this.notes.read(region, this.logger);
            all = note == null ? new HashMap<>() : byChunk(note);
            this.details.put(region, all);
        }
        return all;
    }

    private @NotNull Map<ChunkPlace, List<BlockDetail>> byChunk(@NotNull DetailNotes.Note note) {
        Map<ChunkPlace, List<BlockDetail>> all = new HashMap<>();
        for (BlockDetail detail : note.details()) {
            all.computeIfAbsent(new ChunkPlace(detail.x() >> 4, detail.z() >> 4), chunk -> new ArrayList<>()).add(detail);
        }
        all.keySet().removeIf(chunk -> !isOnMap(chunk));
        return all;
    }

    private @NotNull List<BlockDetail> detailsIn(@NotNull ChunkPlace chunk) {
        return isOnMap(chunk) ? detailsOf(regionOf(chunk)).getOrDefault(chunk, List.of()) : List.of();
    }

    /** All regions of which something may be known. */
    private @NotNull Set<ChunkPlace> regions() {
        Set<ChunkPlace> all = new HashSet<>(this.read.keySet());
        all.addAll(this.details.keySet());
        return all;
    }

    /** Has to follow whenever a chunk has other details than before. */
    private void remember(@NotNull ChunkPlace chunk, @NotNull List<BlockDetail> all) {
        this.heads.remove(chunk);
        this.framed.remove(chunk);
        for (BlockDetail detail : all) {
            if (detail.kind() == BlockDetail.Kind.HEAD) {
                this.heads.add(chunk);
            } else if (detail.kind() == BlockDetail.Kind.MAP) {
                this.framed.computeIfAbsent(chunk, place -> new HashSet<>()).add(HangingLooks.mapIn(detail));
            }
        }
    }

    private static @NotNull ChunkLedger.Place patchOf(@NotNull ChunkPlace chunk) {
        return new ChunkLedger.Place(Math.floorDiv(chunk.x(), PATCH), Math.floorDiv(chunk.z(), PATCH));
    }

    private static long bit(int patchX, int patchZ) {
        int across = REGION / PATCH;
        return 1L << (Math.floorMod(patchZ, across) * across + Math.floorMod(patchX, across));
    }

    private int areaOf(@NotNull ChunkPlace region) {
        return areaOf(region, bitsOf(this.sought));
    }

    /** Whoever has notes of other kinds of things looks for all of them again. For heads alone it is as it was before there were others. */
    private int areaOf(@NotNull ChunkPlace region, int kinds) {
        return Long.hashCode(this.patches.get(region)) + (kinds ^ 1 << BlockDetail.Kind.HEAD.ordinal()) * SPREAD;
    }

    private static int bitsOf(@NotNull Set<BlockDetail.Kind> kinds) {
        return kinds.stream().mapToInt(kind -> 1 << kind.ordinal()).sum();
    }

    private boolean isOnMap(@NotNull ChunkPlace chunk) {
        Long there = this.patches.get(regionOf(chunk));
        return there != null && (there & bit(Math.floorDiv(chunk.x(), PATCH), Math.floorDiv(chunk.z(), PATCH))) != 0;
    }

    boolean holds(@NotNull ChunkPlace chunk) {
        return !detailsIn(chunk).isEmpty();
    }

    /**
     * Which kinds to look for from now on. What nobody wants any more goes out of the notes as well.
     *
     * @return the chunks that the server has to be asked for again, as it was not asked for all of these before
     */
    @NotNull Collection<ChunkPlace> seek(@NotNull Set<BlockDetail.Kind> kinds) {
        Set<BlockDetail.Kind> before = this.sought;
        if (kinds.equals(before)) {
            return List.of();
        }
        this.sought = kinds;
        // The others have only what is wanted now
        List<ChunkPlace> others = regions().stream().filter(region -> !this.read.containsKey(region) || this.read.get(region).area != areaOf(region)).toList();
        if (!kinds.contains(BlockDetail.Kind.SIGN)) {
            this.signs.clear();
        }
        if (!kinds.contains(BlockDetail.Kind.TEXT)) {
            this.texts.clear();
        }
        // Whatever is being read was begun for others
        this.work = null;
        this.known.clear();
        this.lastTouched.clear();
        this.lastLook = -LOOK_EVERY;
        this.read.replaceAll((region, read) -> knowsEnough(region, read) ? new Read(areaOf(region), read.at) : read);
        for (ChunkPlace region : others) {
            for (Map.Entry<ChunkPlace, List<BlockDetail>> chunk : List.copyOf(detailsOf(region).entrySet())) {
                List<BlockDetail> wanted = only(chunk.getValue());
                if (wanted.size() < chunk.getValue().size()) {
                    this.isToForget = true;
                    set(chunk.getKey(), wanted);
                }
            }
        }
        if (this.isToForget) {
            this.unsaved.addAll(this.notes.regions());
            // At once
            this.lastSave = 0;
        }
        if (before == null) {
            // When only the plugin was loaded anew, the server still has them in memory
            return List.copyOf(this.ahead);
        }
        return before.containsAll(kinds) ? List.of() : List.copyOf(this.toldAt.keySet());
    }

    /** Whether a region was searched for all that is looked for now, and maybe for more. */
    private boolean knowsEnough(@NotNull ChunkPlace region, @NotNull Read read) {
        int wanted = bitsOf(this.sought);
        for (int kinds = 0; kinds < 1 << BlockDetail.Kind.values().length && this.patches.containsKey(region); kinds++) {
            if ((kinds & wanted) == wanted && read.area == areaOf(region, kinds)) {
                return true;
            }
        }
        return false;
    }

    private @NotNull List<BlockDetail> only(@NotNull List<BlockDetail> all) {
        return all.stream().filter(detail -> this.sought.contains(detail.kind())).toList();
    }

    /** All with something in them. Unpacks everything for a moment. */
    @NotNull Collection<ChunkPlace> chunks() {
        return regions().stream().flatMap(region -> List.copyOf(detailsOf(region).keySet()).stream()).toList();
    }

    /** The numbers of all maps in frames. */
    @NotNull Set<Integer> mapsInFrames() {
        return this.framed.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
    }

    /** Those in a chunk that can be shown now: heads wait for their skins, and maps for what is on them. @param shown the kinds that the owner wants */
    @NotNull List<BlockDetail> in(@NotNull ChunkPlace chunk, @NotNull Set<BlockDetail.Kind> shown) {
        List<BlockDetail> all = new ArrayList<>();
        for (BlockDetail detail : detailsIn(chunk)) {
            if (shown.contains(detail.kind()) && isHere(detail)) {
                all.add(detail);
            }
        }
        return all;
    }

    private boolean isHere(@NotNull BlockDetail detail) {
        return switch (detail.kind()) {
            case HEAD -> this.skins.number(detail.look()) != null;
            case MAP -> this.maps.pictureOf(HangingLooks.mapIn(detail)) != 0;
            default -> true;
        };
    }

    /** The server says what is in chunks right now. */
    void hear(@NotNull Map<ChunkPlace, List<BlockDetail>> told, long now) {
        told.forEach((chunk, all) -> {
            if (isOnMap(chunk)) {
                this.toldAt.put(chunk, (int) (now / SECOND));
                // The server may have been asked while more was wanted
                List<BlockDetail> wanted = only(all);
                if (this.sought.contains(BlockDetail.Kind.SIGN)) {
                    this.signs.hear(chunk, wanted.stream().filter(detail -> detail.kind() == BlockDetail.Kind.SIGN).toList());
                }
                if (this.sought.contains(BlockDetail.Kind.TEXT)) {
                    this.texts.hear(chunk, wanted.stream().filter(detail -> detail.kind() == BlockDetail.Kind.TEXT).toList());
                }
                if (set(chunk, withoutText(wanted))) {
                    this.ahead.add(chunk);
                }
            }
        });
    }

    /** What players write is never noted. */
    private @NotNull List<BlockDetail> withoutText(@NotNull List<BlockDetail> all) {
        Map<Boolean, List<BlockDetail>> parts = all.stream().collect(Collectors.partitioningBy(detail -> detail.kind() == BlockDetail.Kind.SIGN));
        return Stream.concat(parts.get(false).stream().map(this.texts::withoutText), this.signs.withoutText(parts.get(true)).stream()).toList();
    }

    /** Whoever draws new land has read these chunks. What is in them shows at once, so nothing has to be drawn twice. */
    void find(@NotNull Map<ChunkPlace, Found> all) {
        all.forEach((chunk, found) -> {
            ChunkPlace region = regionOf(chunk);
            Read before = this.read.get(region);
            // The same as whoever looks through the regions leaves out
            if (!isOnMap(chunk) || found.savedAt < this.toldAt.getOrDefault(chunk, 0) || before != null && before.area == areaOf(region) && found.savedAt < before.at) {
                return;
            }
            note(chunk, found.details);
            if (before == null) {
                BitSet chunks = new BitSet();
                chunks.set(placeOf(chunk));
                this.known.merge(region, new Known(found.readAt, chunks), (known, one) -> {
                    known.chunks.or(one.chunks);
                    return new Known(Math.min(known.since, one.since), known.chunks);
                });
            }
        });
    }

    /** Returns whether something is different now. */
    private boolean set(@NotNull ChunkPlace chunk, @NotNull List<BlockDetail> all) {
        List<BlockDetail> before = detailsIn(chunk);
        if (before.size() == all.size() && new HashSet<>(before).equals(new HashSet<>(all))) {
            return false;
        }
        // First, or it may be forgotten before it is noted
        this.unsaved.add(regionOf(chunk));
        if (all.isEmpty()) {
            detailsOf(regionOf(chunk)).remove(chunk);
        } else {
            detailsOf(regionOf(chunk)).put(chunk, List.copyOf(all));
        }
        remember(chunk, all);
        this.framed.getOrDefault(chunk, Set.of()).forEach(this.maps::need);
        this.changed.add(chunk);
        return true;
    }

    /**
     * The chunks that look different since this was last asked, and how many milliseconds each may wait. Each time all of its patch is drawn again and
     * pages wake up. So while the skins of a patch come, the first shows at once, the next after as long again, and so on, and all of them with the last.
     *
     * @param shown the kinds that the owner wants: nobody is asked for skins of heads that do not show
     */
    @NotNull Map<ChunkPlace, Long> changed(long now, @NotNull Set<BlockDetail.Kind> shown) {
        Set<ChunkPlace> waiting = new HashSet<>();
        int news = this.skins.news();
        if (news != this.news || now - this.lastTry >= LOOK_EVERY) {
            this.news = news;
            this.lastTry = now;
            waiting.addAll(this.incomplete.keySet());
            waiting.addAll(this.unasked);
            waiting.removeAll(this.changed);
        }
        if (this.maps.news() != this.newsOfMaps) {
            this.newsOfMaps = this.maps.news();
            this.changed.addAll(this.framed.keySet());
        }
        Map<ChunkPlace, Long> all = new LinkedHashMap<>();
        this.changed.forEach(chunk -> all.put(chunk, 0L));
        Set<ChunkPlace> came = new HashSet<>();
        Set<ChunkLedger.Place> unfinished = new HashSet<>();
        // One patch after the other, as skins come in the order in which they are asked for
        for (ChunkPlace chunk : Stream.concat(this.changed.stream(), waiting.stream()).sorted(BY_PATCH).toList()) {
            List<String> before = this.incomplete.remove(chunk);
            List<String> missing = (before == null || this.changed.contains(chunk) ? headsIn(chunk, shown) : before).stream().filter(look -> this.skins.number(look) == null).toList();
            if (!missing.isEmpty()) {
                this.incomplete.put(chunk, missing);
            }
            if (missing.stream().anyMatch(this.skins::isComing)) {
                unfinished.add(patchOf(chunk));
            }
            if (this.unasked.remove(chunk)) {
                all.put(chunk, 0L);
            } else if (before != null && missing.size() < before.size()) {
                came.add(chunk);
            }
        }
        this.since.keySet().retainAll(unfinished);
        for (ChunkPlace chunk : came) {
            ChunkLedger.Place patch = patchOf(chunk);
            all.putIfAbsent(chunk, unfinished.contains(patch) ? Math.min(now - this.since.computeIfAbsent(patch, place -> now), LONGEST_WAIT) : 0);
        }
        // Those that still wait are in the other list
        this.changed.clear();
        return all;
    }

    /** Has to be told when the owner wants to see other kinds than before, as skins of heads may be missing now. */
    void lookAgain() {
        this.incomplete.clear();
        this.unasked.addAll(this.heads);
    }

    private @NotNull List<String> headsIn(@NotNull ChunkPlace chunk, @NotNull Set<BlockDetail.Kind> shown) {
        return !shown.contains(BlockDetail.Kind.HEAD) || !this.heads.contains(chunk) ? List.of()
                : detailsIn(chunk).stream().filter(detail -> detail.kind() == BlockDetail.Kind.HEAD).map(BlockDetail::look).toList();
    }

    /** Goes on for a moment. Returns whether there was anything to do. */
    boolean goOn(long now) {
        if (!this.unsaved.isEmpty() && now - this.lastSave >= SAVE_EVERY) {
            save(now);
            return true;
        }
        if (this.sought.isEmpty()) {
            return false;
        }
        if (this.sought.contains(BlockDetail.Kind.SIGN)) {
            this.signs.takeDoubtful().forEach(this::readDoubtful);
        }
        if (this.sought.contains(BlockDetail.Kind.TEXT)) {
            this.texts.takeDoubtful().forEach(this::readDoubtful);
        }
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            look();
        }
        if (this.work == null && this.open.isEmpty()) {
            return false;
        }
        ChunkPlace region = this.work == null ? this.open.poll() : this.work.region;
        try {
            if (this.work == null) {
                this.work = start(region);
            }
            if (this.work != null && read(this.work)) {
                this.work = null;
            }
        } catch (IOException | RuntimeException ex) {
            // The next look finds it again
            this.work = null;
            this.logger.log(Level.FINE, "Will look at region " + region + " again later", ex);
        } finally {
            letGoOfFiles();
        }
        return true;
    }

    /**
     * Reads chunks of new land, unless somebody has done so. For entities, which nobody else reads while that is drawn.
     *
     * @param chunks    in the same region
     * @param isStopped whether to leave the rest for the next start
     */
    void findIn(@NotNull List<ChunkPlace> chunks, @NotNull BooleanSupplier isStopped) {
        ChunkPlace region = new ChunkPlace(chunks.getFirst().x() >> 5, chunks.getFirst().z() >> 5);
        if (this.sought == null || this.sought.isEmpty() || this.read.containsKey(region)) {
            return;
        }
        Map<ChunkPlace, Found> found = new HashMap<>();
        try {
            int now = (int) (System.currentTimeMillis() / SECOND);
            int[] savedAt = this.regions.savedAt(region.x(), region.z());
            for (ChunkPlace chunk : savedAt == null ? List.<ChunkPlace>of() : chunks) {
                int saved = savedAt[placeOf(chunk)];
                if (saved != 0 && !isStopped.getAsBoolean()) {
                    List<BlockDetail> all = this.regions.details(chunk.x(), chunk.z(), this.sought);
                    found.put(chunk, new Found(saved, now, all == null ? List.of() : all));
                }
            }
        } catch (IOException | RuntimeException ex) {
            // The next look finds the others
            this.logger.log(Level.FINE, "Will look at region " + region + " again later", ex);
        } finally {
            letGoOfFiles();
        }
        find(found);
    }

    private void look() {
        this.open.clear();
        Set<ChunkPlace> doubtful = this.ahead.stream().filter(this::mayBeLost).map(WorldDetails::regionOf).collect(Collectors.toSet());
        for (ChunkPlace region : this.patches.keySet()) {
            if ((this.work == null || !region.equals(this.work.region)) && (doubtful.contains(region) || touchedAt(region) != this.lastTouched.getOrDefault(region, 0L))) {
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
        for (ChunkPlace chunk : this.ahead.stream().filter(chunk -> regionOf(chunk).equals(region) && mayBeLost(chunk)).toList()) {
            if (savedAt == null || savedAt[placeOf(chunk)] == 0) {
                // It was never saved
                note(chunk, List.of());
            }
        }
        if (savedAt == null) {
            return null;
        }
        int newest = 0;
        for (int saved : savedAt) {
            newest = Math.max(newest, saved);
        }
        Read before = this.read.get(region);
        // All again when another part of the region is on the map now, or other things are looked for. One that is older than it was comes from a backup
        int from = before == null || before.area != areaOf(region) || newest < before.at ? 0 : before.at;
        Known known = this.known.remove(region);
        Work work = new Work(region, touched, savedAt, newest);
        for (int i = 0; i < savedAt.length; i++) {
            // Another chunk may have been saved in the same second, but after the file was read
            boolean isKnown = known != null && known.chunks.get(i) && savedAt[i] < known.since;
            ChunkPlace chunk = chunkOf(region, i);
            if (savedAt[i] != 0 && (savedAt[i] >= from && !isKnown || this.ahead.contains(chunk) && mayBeLost(chunk)) && isOnMap(chunk)) {
                work.chunks.add(i);
            }
        }
        return work;
    }

    /** Of a chunk that was told of. If this server has done so itself, it still has it in memory or has saved it. */
    private boolean mayBeLost(@NotNull ChunkPlace chunk) {
        return !this.toldAt.containsKey(chunk);
    }

    private static @NotNull ChunkPlace regionOf(@NotNull ChunkPlace chunk) {
        return new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5);
    }

    /** Which one of its region it is, row by row. */
    private static int placeOf(@NotNull ChunkPlace chunk) {
        return (chunk.x() & 31) + (chunk.z() & 31) * REGION;
    }

    private static @NotNull ChunkPlace chunkOf(@NotNull ChunkPlace region, int place) {
        return new ChunkPlace(region.x() * REGION + place % REGION, region.z() * REGION + place / REGION);
    }

    private void readFile(@NotNull ChunkPlace chunk) throws IOException {
        List<BlockDetail> all = this.regions.details(chunk.x(), chunk.z(), this.sought);
        note(chunk, all == null ? List.of() : all);
    }

    /** @param all what is saved of the chunk */
    private void note(@NotNull ChunkPlace chunk, @NotNull List<BlockDetail> all) {
        set(chunk, withoutText(all));
        if (this.ahead.remove(chunk)) {
            this.unsaved.add(regionOf(chunk));
        }
        this.toldAt.remove(chunk);
        this.signs.forget(chunk);
        this.texts.forget(chunk);
    }

    /** Reads a chunk whose signs say something else than was noted. The file may have been saved just now, or have lost what the server told. */
    private void readDoubtful(@NotNull ChunkPlace chunk) {
        if (!isOnMap(chunk) || this.toldAt.containsKey(chunk)) {
            return;
        }
        try {
            readFile(chunk);
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.FINE, "Could not look at the signs of chunk " + chunk, ex);
        } finally {
            letGoOfFiles();
        }
    }

    /** What stands on the signs. Any thread may ask that. */
    @NotNull SignTexts signs() {
        return this.signs;
    }

    /** What the displays say. Any thread may ask that. */
    @NotNull DisplayTexts texts() {
        return this.texts;
    }

    /** Goes on for a moment. Returns whether that was the last chunk. */
    private boolean read(@NotNull Work work) {
        long until = System.nanoTime() + AT_ONCE;
        while (!work.chunks.isEmpty()) {
            int place = work.chunks.poll();
            ChunkPlace chunk = chunkOf(work.region, place);
            if (work.savedAt[place] < this.toldAt.getOrDefault(chunk, 0)) {
                continue;
            }
            try {
                readFile(chunk);
            } catch (IOException | RuntimeException ex) {
                // It stays as it was until the file is saved again, or the next start
                work.isWhole = false;
                this.logger.log(Level.FINE, "Could not look at the blocks of chunk " + chunk, ex);
            }
            if (System.nanoTime() - until >= 0 && !work.chunks.isEmpty()) {
                return false;
            }
        }
        if (work.isWhole) {
            // After each start the last chunks are read once more, and mostly there is nothing new to note
            Read read = new Read(areaOf(work.region), work.readAt);
            if (!read.equals(this.read.put(work.region, read))) {
                this.unsaved.add(work.region);
            }
        }
        this.lastTouched.put(work.region, work.touched);
        return true;
    }

    /** Writes down what is only in memory. When that fails, it is tried again later: nobody who saves something else after this has to know. */
    void save(long now) {
        this.lastSave = now;
        if (this.unsaved.isEmpty()) {
            return;
        }
        try {
            Map<ChunkPlace, DetailNotes.Note> fresh = fresh();
            if (this.isToForget) {
                this.notes.clear();
                this.isToForget = false;
            }
            this.notes.write(fresh);
            this.unsaved.clear();
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.FINE, "Will save how some blocks look again later", ex);
        }
    }

    private @NotNull Map<ChunkPlace, DetailNotes.Note> fresh() {
        Map<ChunkPlace, BitSet> ahead = new HashMap<>();
        this.ahead.forEach(chunk -> ahead.computeIfAbsent(regionOf(chunk), region -> new BitSet()).set(placeOf(chunk)));
        Map<ChunkPlace, DetailNotes.Note> fresh = new HashMap<>();
        this.unsaved.forEach(region -> {
            // Without a time everything is read again
            Read read = this.read.getOrDefault(region, new Read(areaOf(region), 0));
            List<BlockDetail> some = detailsOf(region).values().stream().flatMap(List::stream).toList();
            fresh.put(region, new DetailNotes.Note(read.area, read.at, some, ahead.getOrDefault(region, new BitSet())));
        });
        return fresh;
    }

    /** Gives back the memory that only reading and drawing need. */
    void relax() {
        this.details.keySet().retainAll(this.unsaved);
        this.regions.relax();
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
