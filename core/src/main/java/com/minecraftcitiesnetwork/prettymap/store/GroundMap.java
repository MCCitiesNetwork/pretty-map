package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.city.Bounds;
import com.minecraftcitiesnetwork.prettymap.city.Box;
import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystemException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The whole land from far away: one height and one colour per 8 x 8 blocks, and coarser and coarser from there. Only the files that
 * are drawn just now are in memory, and only those around a change are written again. How high everything is stays in memory for good.
 */
public final class GroundMap {

    private static final int FIRST = 3;
    private static final int LAST = 6;
    /** Files of the coarsest level are this wide, so the map starts and ends on multiples of it. */
    public static final int STEP = Piece.CELLS * 2 << LAST;
    private static final int NEAR = 4;
    private static final int LOW = 8;
    /** So many files of each level stay in memory after they were drawn, with about 90 kB each. */
    private static final int AT_ONCE = 32;
    /** So many files of the first level are drawn in one go, unless those below one of the last level are more already. */
    private static final int IN_ONE_GO = 64;
    /** So many answers with exact heights are kept. Most have a few kB. */
    private static final int MOST_TOPS = 8;

    private final PieceStore store;
    private final int spotX;
    private final int spotZ;
    private final int size;
    /** The first of them has one spot per 8 x 8 blocks. */
    private final GroundLevel[] levels = new GroundLevel[LAST - FIRST + 1];
    private final GroundTops tops;
    /** What has to be drawn since the files were. */
    private final List<Change> changed = new ArrayList<>();
    /** What was only touched, and can wait. */
    private final Set<Change> touched = new LinkedHashSet<>();
    /** Where a file could not be read. */
    private final List<Box> lost = new ArrayList<>();
    /** What {@link #draw} has not told yet, as it could not do all. */
    private Drawn untold = new Drawn(new ArrayList<>(), new HeightNews());
    private boolean isStarting = true;
    private final Box all;
    /** Counts how often the heights became others. */
    private volatile int topsVersion;
    private volatile Packed packedRough;
    private final Object roughLock = new Object();
    /** Heights that somebody asked for just now, as all who come see the same places first. */
    private final Map<Tops, byte[]> packedTops = new ConcurrentHashMap<>();

    /** Where 64 x 64 heights lie: blocks divided by 512. */
    public record Place(int x, int z) {
    }

    /**
     * A place of the first level.
     *
     * @param isOther whether the land is different there. Otherwise only the files may be behind, and all heights are known
     */
    private record Change(@NotNull Box place, boolean isOther) {
    }

    private record Packed(int version, byte @NotNull [] content) {
    }

    private record Tops(int version, @NotNull List<Place> places) {
    }

    /**
     * What is different now.
     *
     * @param files the files to load again
     * @param tops  the heights that are other ones
     */
    public record Drawn(@NotNull List<PieceStore.Key> files, @NotNull HeightNews tops) {
    }

    /** The square from west and north, both multiples of {@link #STEP}, {@code steps} steps wide and long, as far as the store has land there. */
    public GroundMap(@NotNull PieceStore store, int west, int north, int steps) throws IOException {
        this(store, west, north, steps, AT_ONCE);
    }

    /** @param atOnce so many files of each level may be in memory, besides those that were changed */
    GroundMap(@NotNull PieceStore store, int west, int north, int steps, int atOnce) throws IOException {
        this.store = store;
        this.spotX = west / Patch.Ground.SPOT;
        this.spotZ = north / Patch.Ground.SPOT;
        this.size = steps * STEP / Patch.Ground.SPOT;
        for (int i = 0; i < this.levels.length; i++) {
            this.levels[i] = new GroundLevel(store, FIRST + i, this.spotX >> i, this.spotZ >> i, this.size >> i, atOnce, brokenAt(i));
        }
        this.tops = new GroundTops(this.size);
        this.all = new Box(0, 0, this.size, this.size);
        start();
        this.isStarting = false;
    }

    private @NotNull GroundLevel.Broken brokenAt(int level) {
        return new GroundLevel.Broken() {

            @Override
            public boolean isBroken(@NotNull IOException problem) {
                return !(problem instanceof FileSystemException) || GroundMap.this.isStarting;
            }

            @Override
            public boolean mend(@NotNull Box area) throws IOException {
                if (level == 0) {
                    GroundMap.this.lost.add(area);
                    // Its neighbours show a row of it
                    GroundMap.this.changed.add(new Change(area.grow(1).in(GroundMap.this.all), true));
                    return false;
                }
                // All that it held is in the files of the level before. Many may be broken, so those do not stay
                GroundMap.this.levels[level - 1].with(new Box(area.x() * 2, area.z() * 2, area.wide() * 2, area.deep() * 2), () -> halve(level, area));
                return true;
            }
        };
    }

    /** Finds out how high everything is, from the finest files, which hold all there is. */
    private void start() throws IOException {
        List<PieceStore.State> files = this.store.filesOf(FIRST).stream().filter(file -> this.levels[0].areaOf(file.key()).meets(this.all)).toList();
        // What was read of them, column by column. The ground of a file also depends on those around it
        Map<PieceStore.Key, Halves> read = new HashMap<>();
        int next = 0;
        int column = Integer.MIN_VALUE;
        for (PieceStore.State file : files) {
            int x = file.key().x();
            if (x != column) {
                column = x;
                read.keySet().removeIf(key -> key.x() < x - 1);
                for (; next < files.size() && files.get(next).key().x() <= x + 1; next++) {
                    PieceStore.Key key = files.get(next).key();
                    read.put(key, halvesOf(this.levels[0].areaOf(key)));
                }
            }
            startTops(file.key(), read);
        }
        // The coarser ones and those beside them may not have come to the disk after these
        this.store.unsure().stream().filter(file -> file.level() == FIRST).map(this.levels[0]::areaOf).filter(this.all::meets)
                .forEach(area -> this.changed.add(new Change(area.grow(1).in(this.all), false)));
    }

    /** Half of all heights in a file, row by row: of the land, and of the highest there, which is the same array where nothing floats. */
    private record Halves(byte @NotNull [] land, byte @NotNull [] highest) {
    }

    private @NotNull Halves halvesOf(@NotNull Box area) throws IOException {
        this.levels[0].bring(area);
        byte[] land = new byte[area.columns()];
        byte[] highest = land;
        for (int i = 0; i < land.length; i++) {
            int x = area.x() + i % area.wide();
            int z = area.z() + i / area.wide();
            land[i] = (byte) (this.levels[0].height(x, z) / 2);
            byte top = highestOf(x, z);
            if (top != land[i] && highest == land) {
                highest = land.clone();
            }
            highest[i] = top;
        }
        this.levels[0].forgetSome();
        return new Halves(land, highest);
    }

    /** Half of how high the land reaches there, or what floats above it. */
    private byte highestOf(int x, int z) {
        return (byte) (Math.max(this.levels[0].height(x, z), Floating.top(this.levels[0].floating(x, z))) / 2);
    }

    /** Beyond the edge of the square goes on what lies at the edge. */
    private void repeatEdge(byte @NotNull [] heights, @NotNull Box around) {
        Box inside = around.in(this.all);
        for (int i = 0; i < heights.length && !inside.equals(around); i++) {
            int x = Math.clamp(around.x() + i % around.wide(), inside.x(), inside.endX() - 1);
            int z = Math.clamp(around.z() + i / around.wide(), inside.z(), inside.endZ() - 1);
            heights[i] = heights[(z - around.z()) * around.wide() + x - around.x()];
        }
    }

    private void startTops(@NotNull PieceStore.Key file, @NotNull Map<PieceStore.Key, Halves> read) {
        int wide = GroundLevel.WIDE;
        Box area = this.levels[0].areaOf(file);
        Box around = area.grow(NEAR);
        byte[] near = new byte[around.columns()];
        for (int i = 0; i < 9; i++) {
            PieceStore.Key beside = new PieceStore.Key(FIRST, file.x() + i % 3 - 1, file.z() + i / 3 - 1);
            Halves halves = read.get(beside);
            Box from = this.levels[0].areaOf(beside);
            Box part = from.in(around);
            for (int z = part.z(); z < part.endZ() && halves != null; z++) {
                System.arraycopy(halves.land, (z - from.z()) * wide + part.x() - from.x(), near, (z - around.z()) * around.wide() + part.x() - around.x(), part.wide());
            }
        }
        repeatEdge(near, around);
        byte[] ground = LowGround.of(near, around.wide(), NEAR, LOW);
        byte[] heights = new byte[GroundTops.BYTES];
        for (int k = 0; k < PieceStore.PIECES; k++) {
            int west = (k & 1) * GroundTops.WIDE;
            int north = (k >> 1) * GroundTops.WIDE;
            for (int row = 0; row < GroundTops.WIDE; row++) {
                System.arraycopy(read.get(file).highest, (north + row) * wide + west, heights, row * GroundTops.WIDE, GroundTops.WIDE);
                System.arraycopy(ground, (north + row) * wide + west, heights, PackedTops.SPOTS + row * GroundTops.WIDE, GroundTops.WIDE);
            }
            this.tops.put((area.x() + west) / GroundTops.WIDE, (area.z() + north) / GroundTops.WIDE, heights);
        }
        this.topsVersion++;
    }

    /** Whether nobody knows what the land of a patch looks like from afar, as its file was broken or gone. It has to be drawn again. */
    public boolean isLost(int patchX, int patchZ) {
        Box patch = placeOf(patchX, patchZ);
        return this.lost.stream().anyMatch(patch::meets);
    }

    /** Whether {@link #isLost} may be true for any patch: files can break at any time. */
    public boolean hasLost() {
        return !this.lost.isEmpty();
    }

    /** Has to be called once somebody has seen to it that what was lost is drawn again, also after a kill. Nothing is drawn before. */
    public void forgetLost() {
        this.lost.clear();
    }

    private @NotNull Box placeOf(int patchX, int patchZ) {
        return new Box(patchX * Patch.Ground.SPOTS - this.spotX, patchZ * Patch.Ground.SPOTS - this.spotZ,
                Patch.Ground.SPOTS, Patch.Ground.SPOTS);
    }

    public int size() {
        return this.size;
    }

    /** When it throws, nothing has changed. */
    public void put(int patchX, int patchZ, @NotNull Patch.Ground ground) throws IOException {
        int wide = ground.wide();
        int west = patchX * Patch.Ground.SPOTS + ground.x() - this.spotX;
        int north = patchZ * Patch.Ground.SPOTS + ground.z() - this.spotZ;
        // Also when nothing turns out to be different again and again, so that there is nothing to draw
        this.levels[0].forgetSome();
        this.levels[0].bring(new Box(west, north, wide, ground.heights().length / wide));
        Bounds different = new Bounds();
        for (int i = 0; i < ground.heights().length; i++) {
            int x = west + i % wide;
            int z = north + i / wide;
            if (this.levels[0].set(x, z, ground.heights()[i], ground.colours()[i], ground.floating()[i])) {
                different.add(x, z);
            }
        }
        if (!different.isEmpty()) {
            this.changed.add(new Change(different.box(), true));
        }
    }

    /** Takes a patch away, if it lies in the square at all. When it throws, nothing has changed. */
    public void remove(int patchX, int patchZ) throws IOException {
        Box place = placeOf(patchX, patchZ).in(this.all);
        if (place.columns() == 0) {
            return;
        }
        this.levels[0].bring(place);
        for (int i = 0; i < place.columns(); i++) {
            int x = place.x() + i % place.wide();
            int z = place.z() + i / place.wide();
            this.levels[0].set(x, z, 0, 0, 0);
        }
        this.changed.add(new Change(place, true));
    }

    /** The files of land that lies beyond the square, from when it was another one. */
    public @NotNull List<PieceStore.Key> filesBeyond() {
        List<PieceStore.Key> beyond = new ArrayList<>();
        for (int level = FIRST; level <= LAST; level++) {
            int wide = Piece.CELLS * 2 << level - FIRST;
            this.store.filesOf(level).stream().map(PieceStore.State::key)
                    .filter(file -> !new Box(file.x() * wide - this.spotX, file.z() * wide - this.spotZ, wide, wide).meets(this.all))
                    .forEach(beyond::add);
        }
        return beyond;
    }

    /** Draws the files along the edge of the square again, as they also hold one row of what was beyond it. */
    public void touchEdge() {
        int last = this.size - 1;
        for (Box edge : List.of(new Box(0, 0, this.size, 1), new Box(0, last, this.size, 1), new Box(0, 0, 1, this.size), new Box(last, 0, 1, this.size))) {
            this.changed.add(new Change(edge, false));
        }
    }

    /** Looks at a patch again even if it did not change, as nobody knows what is in the files. */
    public void touch(int patchX, int patchZ) {
        Box place = placeOf(patchX, patchZ);
        // New land has just changed as a whole
        if (this.changed.isEmpty() || !this.changed.getLast().place.equals(place)) {
            this.touched.add(new Change(place, false));
        }
    }

    /** Whether there is something to draw that is not as it was. */
    public boolean isChanged() {
        return !this.changed.isEmpty();
    }

    /**
     * Draws the files again that show something new. When it throws, the next time goes on with the rest. It also ends when it finds land that is
     * lost ({@link #hasLost}), before anything is on the disk that says there is none. Once somebody has seen to it, the next drawing does the rest.
     */
    public @NotNull Drawn draw() throws IOException {
        this.changed.addAll(this.touched);
        this.touched.clear();
        return drawChanged();
    }

    /**
     * The same without what was only {@link #touch}ed. That can wait until much of it has come together, as each file is then read
     * only once. But it has to be drawn before the store is saved.
     */
    public @NotNull Drawn drawChanged() throws IOException {
        try {
            TreeMap<Integer, Set<Change>> waiting = inOrder();
            this.changed.clear();
            waiting.values().forEach(this.changed::addAll);
            while (!waiting.isEmpty() && !hasLost()) {
                List<Change> places = takeForOneGo(waiting);
                if (draw(places, waiting.keySet())) {
                    this.changed.subList(0, places.size()).clear();
                }
                forgetSome();
            }
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
        Drawn drawn = this.untold;
        this.untold = new Drawn(new ArrayList<>(), new HeightNews());
        return drawn;
    }

    /** All that changed, by the files of the last level in which it shows. */
    private @NotNull TreeMap<Integer, Set<Change>> inOrder() {
        TreeMap<Integer, Set<Change>> files = new TreeMap<>();
        for (Change change : this.changed) {
            for (int file : lastFilesIn(0, change.place)) {
                Box area = this.levels[this.levels.length - 1].areaOf(file);
                int spots = 1 << this.levels.length - 1;
                files.computeIfAbsent(file, number -> new LinkedHashSet<>())
                        .add(new Change(change.place.in(new Box(area.x() * spots, area.z() * spots, area.wide() * spots, area.deep() * spots)), change.isOther));
            }
        }
        return files;
    }

    /** The numbers of the files of the last level that show a place of another one. */
    private @NotNull List<Integer> lastFilesIn(int level, @NotNull Box place) {
        int spots = 1 << this.levels.length - 1 - level;
        return this.levels[this.levels.length - 1].filesIn(place.onMultiplesOf(spots).dividedBy(spots));
    }

    /** Takes as many of them as are drawn in one go, or too much would be in memory at once. */
    private @NotNull List<Change> takeForOneGo(@NotNull TreeMap<Integer, Set<Change>> waiting) {
        Set<Integer> files = new HashSet<>();
        List<Change> places = new ArrayList<>();
        while (!waiting.isEmpty()) {
            Set<Change> next = waiting.firstEntry().getValue();
            next.forEach(change -> files.addAll(this.levels[0].filesIn(change.place.grow(2 * NEAR))));
            if (!places.isEmpty() && files.size() > IN_ONE_GO) {
                return places;
            }
            places.addAll(next);
            waiting.pollFirstEntry();
        }
        return places;
    }

    /**
     * Returns whether it did, and did not find land that is lost.
     *
     * @param later the files of the last level that are drawn after this
     */
    private boolean draw(@NotNull List<Change> changes, @NotNull Set<Integer> later) throws IOException {
        List<Box> changed = changes.stream().map(Change::place).toList();
        List<Box> other = changes.stream().filter(Change::isOther).map(Change::place).toList();
        List<Box> places = changed;
        // First of all, as nothing of this may fail halfway because a file cannot be read
        for (int i = 0; i < this.levels.length; i++) {
            for (Box place : places) {
                this.levels[i].bringToChange(place);
            }
            places = halved(places);
        }
        for (Box place : other) {
            this.levels[0].bring(place.grow(2 * NEAR));
        }
        if (hasLost()) {
            return false;
        }
        for (Box place : other) {
            findTops(place, this.untold.tops);
        }
        places = changed;
        for (int i = 0; i < this.levels.length; i++) {
            for (Box place : places) {
                if (i > 0) {
                    halve(i, place);
                }
            }
            places.forEach(this.levels[i]::spread);
            int level = i;
            this.levels[i].write(file -> lastFilesIn(level, file.grow(1)).stream().anyMatch(later::contains), this.untold.files);
            places = halved(places);
        }
        return true;
    }

    private static @NotNull List<Box> halved(@NotNull List<Box> places) {
        return places.stream().map(place -> place.onMultiplesOf(2).dividedBy(2)).toList();
    }

    private void forgetSome() {
        for (GroundLevel level : this.levels) {
            level.forgetSome();
        }
    }

    /** Gives back the memory that only drawing needs. */
    public void relax() {
        for (GroundLevel level : this.levels) {
            level.forgetAll();
        }
    }

    /** Works out a place of a level from the one before, which has twice as many spots to a side. */
    private void halve(int level, @NotNull Box place) {
        GroundLevel from = this.levels[level - 1];
        int[] four = new int[4];
        for (int i = 0; i < place.columns(); i++) {
            int x = place.x() + i % place.wide();
            int z = place.z() + i / place.wide();
            int count = 0;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int k = 0; k < 4; k++) {
                four[k] = from.height(x * 2 + (k & 1), z * 2 + (k >> 1));
                if (four[k] != 0) {
                    int colour = from.colour(x * 2 + (k & 1), z * 2 + (k >> 1));
                    count++;
                    red += colour >> 16 & 255;
                    green += colour >> 8 & 255;
                    blue += colour & 255;
                }
            }
            Arrays.sort(four);
            this.levels[level].set(x, z, four[2], count == 0 ? 0 : red / count << 16 | green / count << 8 | blue / count, Floating.half(from.floating(x * 2, z * 2), from.floating(x * 2 + 1, z * 2),
                    from.floating(x * 2, z * 2 + 1), from.floating(x * 2 + 1, z * 2 + 1)));
        }
    }

    /** Looks at the heights around a place again, and tells where they are others. */
    private void findTops(@NotNull Box changed, @NotNull HeightNews different) {
        Box place = changed.grow(NEAR).in(this.all);
        Box around = place.grow(NEAR);
        byte[] near = new byte[around.columns()];
        Box inside = around.in(this.all);
        for (int z = inside.z(); z < inside.endZ(); z++) {
            for (int x = inside.x(); x < inside.endX(); x++) {
                near[(z - around.z()) * around.wide() + x - around.x()] = (byte) (this.levels[0].height(x, z) / 2);
            }
        }
        repeatEdge(near, around);
        byte[] ground = LowGround.of(near, around.wide(), NEAR, LOW);
        long cells = (long) this.size * this.size;
        boolean isOther = false;
        byte[] heights = new byte[GroundTops.BYTES];
        Box tiles = place.onMultiplesOf(GroundTops.WIDE).dividedBy(GroundTops.WIDE);
        for (int tile = 0; tile < tiles.columns(); tile++) {
            int tileX = tiles.x() + tile % tiles.wide();
            int tileZ = tiles.z() + tile / tiles.wide();
            this.tops.read(tileX, tileZ, heights, 0);
            boolean isTileOther = false;
            Place name = new Place(tileX + this.spotX / GroundTops.WIDE, tileZ + this.spotZ / GroundTops.WIDE);
            Box part = new Box(tileX * GroundTops.WIDE, tileZ * GroundTops.WIDE, GroundTops.WIDE, GroundTops.WIDE).in(place);
            for (int i = 0; i < part.columns(); i++) {
                int x = part.x() + i % part.wide();
                int z = part.z() + i / part.wide();
                byte highest = highestOf(x, z);
                byte lowest = ground[(z - place.z()) * place.wide() + x - place.x()];
                int at = z % GroundTops.WIDE * GroundTops.WIDE + x % GroundTops.WIDE;
                if (heights[at] != highest) {
                    heights[at] = highest;
                    isTileOther = true;
                    different.add((long) z * this.size + x, highest & 255, name);
                }
                if (heights[PackedTops.SPOTS + at] != lowest) {
                    heights[PackedTops.SPOTS + at] = lowest;
                    isTileOther = true;
                    different.add(cells + (long) z * this.size + x, lowest & 255, name);
                }
            }
            if (isTileOther) {
                this.tops.put(tileX, tileZ, heights);
                isOther = true;
            }
        }
        if (isOther) {
            this.topsVersion++;
        }
    }

    /** How many files are in memory, of the level that has the most. */
    int filesHere() {
        return Arrays.stream(this.levels).mapToInt(GroundLevel::filesHere).max().orElse(0);
    }

    /** The file rough.gz as it is now: small enough to come before the first picture. Any thread may ask. */
    public byte @NotNull [] rough() throws IOException {
        Packed packed = this.packedRough;
        if (packed != null && packed.version == this.topsVersion) {
            return packed.content;
        }
        // When many pages ask at once, one of them packs it for all
        synchronized (this.roughLock) {
            int version = this.topsVersion;
            if (this.packedRough == null || this.packedRough.version != version) {
                this.packedRough = new Packed(version, Pack.zip(this.tops::writeRoughTo));
            }
            return this.packedRough.content;
        }
    }

    /** One of the files in tops/: the heights of these places one after the other. Any thread may ask. */
    public byte @NotNull [] topsAt(@NotNull List<Place> places) throws IOException {
        Tops wanted = new Tops(this.topsVersion, places);
        byte[] known = this.packedTops.get(wanted);
        if (known != null) {
            return known;
        }
        if (this.packedTops.size() >= MOST_TOPS || this.packedTops.keySet().stream().anyMatch(tops -> tops.version != wanted.version)) {
            this.packedTops.clear();
        }
        try {
            // When many ask at once, one of them packs it for all
            return this.packedTops.computeIfAbsent(wanted, tops -> {
                try {
                    return pack(places);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }

    private byte @NotNull [] pack(@NotNull List<Place> places) throws IOException {
        byte[] all = new byte[places.size() * GroundTops.BYTES];
        for (int i = 0; i < places.size(); i++) {
            this.tops.read(places.get(i).x() - this.spotX / GroundTops.WIDE, places.get(i).z() - this.spotZ / GroundTops.WIDE, all, i * GroundTops.BYTES);
        }
        return Pack.zip(all);
    }

    /** How high the 8 x 8 blocks around this one are, or null where nothing is drawn. Any thread may ask. */
    public @Nullable Heights heightsAt(int x, int z) {
        int column = Math.floorDiv(x, Patch.Ground.SPOT) - this.spotX;
        int row = Math.floorDiv(z, Patch.Ground.SPOT) - this.spotZ;
        // Asking for the version first shows this thread all heights that were there before it
        int both = this.topsVersion == 0 ? 0 : this.tops.bothAt(column, row);
        int highest = both & 255;
        if (highest == 0) {
            return null;
        }
        int ground = both >> 8;
        if (ground == 0) {
            ground = groundAtTheEdge(column, row);
        }
        // In a pit the ground around it is higher
        return new Heights(Math.min(ground, highest) * 2 + PatchBuilder.BOTTOM, highest * 2 + PatchBuilder.BOTTOM);
    }

    /** Where much around a spot is not drawn, all of that counts as the lowest ground. This leaves it out. */
    private int groundAtTheEdge(int column, int row) {
        int wide = 2 * NEAR + 1;
        int[] drawn = new int[wide * wide];
        int count = 0;
        for (int i = 0; i < drawn.length; i++) {
            int height = this.tops.highestAt(column + i % wide - NEAR, row + i / wide - NEAR);
            if (height > 0) {
                drawn[count++] = height;
            }
        }
        Arrays.sort(drawn, 0, count);
        return count == 0 ? 0 : drawn[count * LOW / drawn.length];
    }
}
