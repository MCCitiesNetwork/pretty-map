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
import java.nio.ByteBuffer;
import java.nio.file.FileSystemException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The whole land from far away: one height and one colour per 8 x 8 blocks, and coarser and coarser from there. Of the first level,
 * which is the largest, only some is in memory, and the rest is read from its files again when it is needed. Only the files around
 * a change are written again, and after a start all comes from those of the first level.
 */
public final class GroundMap {

    private static final int FIRST = 3;
    private static final int LAST = 6;
    /** Files of the coarsest level are this wide, so the map starts and ends on multiples of it. */
    public static final int STEP = Piece.CELLS * 2 << LAST;
    private static final int WIDE = Piece.CELLS + 2;
    private static final int NEAR = 4;
    private static final int LOW = 8;
    private static final int TALLEST = 512;
    /** How many bytes tell of something that floats. */
    private static final int FLOATING = 9;
    /**
     * So many files of the first level are in memory, each with up to 100 kB: all of a world of 22,000 blocks. More than three rows of
     * them have to fit in, or a start reads each several times.
     */
    private static final int AT_ONCE = 512;
    /** So many answers with exact heights are kept. Most have a few kB. */
    private static final int MOST_TOPS = 8;

    private final PieceStore store;
    private final int spotX;
    private final int spotZ;
    private final int size;
    /** The first of them has one spot per 8 x 8 blocks. */
    private final GroundLevel[] levels = new GroundLevel[LAST - FIRST + 1];
    private final GroundTops tops;
    /** Where the first level is different since the files were drawn. */
    private final List<Box> changed = new ArrayList<>();
    /** Where a file could not be read. */
    private final List<Box> lost = new ArrayList<>();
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

    private record Packed(int version, byte @NotNull [] content) {
    }

    private record Tops(int version, @NotNull List<Place> places) {
    }

    /**
     * What is different now.
     *
     * @param files the files to load again
     * @param tops  for each height that is another one now its place, row by row through all roofs and then all ground, and the
     *              new number
     */
    public record Drawn(@NotNull List<PieceStore.Key> files, @NotNull List<int[]> tops) {
    }

    /** The square from west and north, both multiples of {@link #STEP}, {@code steps} steps wide and long, as far as the store has land there. */
    public GroundMap(@NotNull PieceStore store, int west, int north, int steps) throws IOException {
        this(store, west, north, steps, AT_ONCE);
    }

    /** @param atOnce so many files of the first level may be in memory */
    GroundMap(@NotNull PieceStore store, int west, int north, int steps, int atOnce) throws IOException {
        this.store = store;
        this.spotX = west / Patch.Ground.SPOT;
        this.spotZ = north / Patch.Ground.SPOT;
        this.size = steps * STEP / Patch.Ground.SPOT;
        this.levels[0] = new GroundLevel(this.size, new GroundLevel.Source() {

            @Override
            public boolean holds(int squareX, int squareZ) {
                return GroundMap.this.store.stateOf(fileAt(squareX, squareZ)).pieces() != 0;
            }

            @Override
            public void read(int squareX, int squareZ) throws IOException {
                GroundMap.this.read(GroundMap.this.store.stateOf(fileAt(squareX, squareZ)));
            }
        }, atOnce);
        for (int i = 1; i < this.levels.length; i++) {
            this.levels[i] = new GroundLevel(this.size >> i);
        }
        this.tops = new GroundTops(this.size);
        this.all = new Box(0, 0, this.size, this.size);
        start();
        this.isStarting = false;
    }

    private @NotNull PieceStore.Key fileAt(int squareX, int squareZ) {
        return new PieceStore.Key(FIRST, this.spotX / Piece.CELLS / 2 + squareX, this.spotZ / Piece.CELLS / 2 + squareZ);
    }

    /** The finest files hold all there is, so the rest is worked out from them, one after the other. */
    private void start() throws IOException {
        for (PieceStore.State file : this.store.filesOf(FIRST)) {
            Box place = areaOf(file.key());
            if (!place.meets(this.all)) {
                continue;
            }
            Box coarse = place;
            for (int i = 1; i < this.levels.length; i++) {
                coarse = coarse.dividedBy(2);
                halve(i, coarse);
            }
            findTops(place, null);
        }
        // The coarser ones may not have come to the disk after these
        this.store.unsure().stream().filter(file -> file.level() == FIRST && areaOf(file).meets(this.all)).forEach(file -> this.changed.add(areaOf(file)));
    }

    /** The spots that a file of the first level covers. */
    private @NotNull Box areaOf(@NotNull PieceStore.Key file) {
        return new Box(file.x() * Piece.CELLS * 2 - this.spotX, file.z() * Piece.CELLS * 2 - this.spotZ, Piece.CELLS * 2, Piece.CELLS * 2);
    }

    /** Reads a file of the first level. When it is broken, its land is lost. */
    private void read(@NotNull PieceStore.State file) throws IOException {
        try {
            take(file);
        } catch (IOException ex) {
            if (ex instanceof FileSystemException && !this.isStarting) {
                // Nothing is wrong with the file, such as when too many are open. Whoever needed it tries again later
                throw ex;
            }
            this.store.discard(file.key());
            this.lost.add(areaOf(file.key()));
        }
    }

    /** The other way round than {@link #piece}. */
    private void take(@NotNull PieceStore.State file) throws IOException {
        List<ByteBuffer> parts = this.store.parts(file.key());
        int cells = WIDE * WIDE;
        // All of them first, so that nothing is taken from a file that is broken
        for (int k = 0; k < parts.size(); k++) {
            int length = parts.get(k).remaining();
            if (length > 0 != ((file.pieces() >> k & 1) == 1)
                    || length > 0 && (length < 5 * cells || (length - 5 * cells) % FLOATING != 0)) {
                throw new IOException("A file of the map is broken");
            }
        }
        for (int k = 0; k < parts.size(); k++) {
            ByteBuffer part = parts.get(k);
            int count = (part.remaining() - 5 * cells) / FLOATING;
            // Where its first spot lies, which belongs to the piece beside it
            int west = areaOf(file.key()).x() + (k & 1) * Piece.CELLS - 1;
            int north = areaOf(file.key()).z() + (k >> 1) * Piece.CELLS - 1;
            for (int i = 0; i < cells && part.hasRemaining(); i++) {
                int height = part.get(i) & 255 | (part.get(i + cells) & 255) << 8;
                if (height != 0 && isInside(i)) {
                    this.levels[0].set(west + i % WIDE, north + i / WIDE, height, number(part, i + 2 * cells, cells, 3));
                }
            }
            for (int i = 0; i < count; i++) {
                int[] numbers = new int[FLOATING];
                for (int n = 0; n < FLOATING; n++) {
                    numbers[n] = part.get(5 * cells + n * count + i) & 255;
                }
                int at = numbers[0] | numbers[1] << 8;
                if (at < cells && isInside(at)) {
                    this.levels[0].setFloating(west + at % WIDE, north + at / WIDE, Floating.of(numbers[2] | numbers[3] << 8,
                            numbers[4] | numbers[5] << 8, numbers[6] << 16 | numbers[7] << 8 | numbers[8]));
                }
            }
        }
    }

    /** Several bytes that lie so far apart as one number, the highest first. */
    private static int number(@NotNull ByteBuffer from, int at, int step, int bytes) {
        int number = 0;
        for (int i = 0; i < bytes; i++) {
            number = number << 8 | from.get(at + i * step) & 255;
        }
        return number;
    }

    /** Whether a cell belongs to the piece itself, and not to the row around it. */
    private static boolean isInside(int cell) {
        return cell % WIDE > 0 && cell % WIDE <= Piece.CELLS && cell / WIDE > 0 && cell / WIDE <= Piece.CELLS;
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

    /** Has to be called once somebody has seen to it that what was lost is drawn again. */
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
        this.levels[0].bring(west, north, wide, ground.heights().length / wide);
        Bounds different = new Bounds();
        for (int i = 0; i < ground.heights().length; i++) {
            int x = west + i % wide;
            int z = north + i / wide;
            if (this.levels[0].set(x, z, ground.heights()[i], ground.colours()[i])
                    | this.levels[0].setFloating(x, z, ground.floating()[i])) {
                different.add(x, z);
            }
        }
        if (!different.isEmpty()) {
            this.changed.add(different.box());
        }
    }

    /** Takes a patch away, if it lies in the square at all. When it throws, nothing has changed. */
    public void remove(int patchX, int patchZ) throws IOException {
        Box place = placeOf(patchX, patchZ).in(this.all);
        if (place.columns() == 0) {
            return;
        }
        this.levels[0].bring(place.x(), place.z(), place.wide(), place.deep());
        for (int i = 0; i < place.columns(); i++) {
            int x = place.x() + i % place.wide();
            int z = place.z() + i / place.wide();
            this.levels[0].set(x, z, 0, 0);
            this.levels[0].setFloating(x, z, 0);
        }
        this.changed.add(place);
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
        this.changed.addAll(List.of(new Box(0, 0, this.size, 1), new Box(0, last, this.size, 1),
                new Box(0, 0, 1, this.size), new Box(last, 0, 1, this.size)));
    }

    /** Draws a patch again even if it did not change, as nobody knows what is in the files. */
    public void touch(int patchX, int patchZ) {
        this.changed.add(placeOf(patchX, patchZ));
    }

    public boolean isChanged() {
        return !this.changed.isEmpty();
    }

    /** Draws the files again that show something new. When it throws, the next time does all of it again. */
    public @NotNull Drawn draw() throws IOException {
        try {
            return drawChanged();
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }

    private @NotNull Drawn drawChanged() throws IOException {
        Drawn drawn = new Drawn(new ArrayList<>(), new ArrayList<>());
        List<Box> places = List.copyOf(this.changed);
        for (Box place : places) {
            // Before anything counts as told: these files, and the row around them that they also hold
            Box needed = place.grow(NEAR).in(this.all).onMultiplesOf(Piece.CELLS * 2).grow(1).in(this.all);
            this.levels[0].bring(needed.x(), needed.z(), needed.wide(), needed.deep());
        }
        for (Box place : places) {
            findTops(place, drawn.tops);
        }
        for (int i = 0; i < this.levels.length; i++) {
            if (i > 0) {
                places = places.stream().map(place -> place.onMultiplesOf(2).dividedBy(2)).toList();
                for (Box place : places) {
                    halve(i, place);
                }
            }
            for (PieceStore.Key key : filesAround(i, places)) {
                ByteBuffer[] parts = new ByteBuffer[4];
                for (int k = 0; k < 4; k++) {
                    parts[k] = piece(i, (key.x() * 2 + (k & 1)) * Piece.CELLS - (this.spotX >> i),
                            (key.z() * 2 + (k >> 1)) * Piece.CELLS - (this.spotZ >> i));
                }
                if (this.store.put(key, parts)) {
                    drawn.files.add(key);
                }
            }
        }
        this.changed.clear();
        this.levels[0].written();
        return drawn;
    }

    /** All files of a level that hold any of the places. Pieces have one more cell around them. */
    private @NotNull Set<PieceStore.Key> filesAround(int level, @NotNull List<Box> places) {
        Set<PieceStore.Key> keys = new LinkedHashSet<>();
        Box all = new Box(0, 0, this.size >> level, this.size >> level);
        for (Box place : places) {
            Box files = place.grow(1).in(all).onMultiplesOf(Piece.CELLS * 2).dividedBy(Piece.CELLS * 2);
            for (int i = 0; i < files.columns(); i++) {
                keys.add(new PieceStore.Key(FIRST + level,
                        (this.spotX >> level) / Piece.CELLS / 2 + files.x() + i % files.wide(),
                        (this.spotZ >> level) / Piece.CELLS / 2 + files.z() + i / files.wide()));
            }
        }
        return keys;
    }

    private @Nullable ByteBuffer piece(int level, int fromX, int fromZ) {
        GroundLevel spots = this.levels[level];
        int wide = spots.size();
        int cells = WIDE * WIDE;
        byte[] out = new byte[cells * 5];
        boolean any = false;
        List<int[]> floating = new ArrayList<>();
        for (int i = 0; i < cells; i++) {
            int x = fromX + i % WIDE - 1;
            int z = fromZ + i / WIDE - 1;
            // Something floats only where there is land below it, so this leaves none of that out
            if (x < 0 || z < 0 || x >= wide || z >= wide || spots.height(x, z) == 0) {
                continue;
            }
            long above = spots.floating(x, z);
            if (above != 0) {
                int colour = Floating.colour(above);
                floating.add(new int[] {i, i >> 8, Floating.top(above), Floating.top(above) >> 8, Floating.bottom(above),
                    Floating.bottom(above) >> 8, colour >> 16, colour >> 8, colour});
            }
            int height = spots.height(x, z);
            int colour = spots.colour(x, z);
            out[i] = (byte) height;
            out[i + cells] = (byte) (height >> 8);
            out[i + 2 * cells] = (byte) (colour >> 16);
            out[i + 3 * cells] = (byte) (colour >> 8);
            out[i + 4 * cells] = (byte) colour;
            any |= isInside(i);
        }
        return any ? ByteBuffer.wrap(floating.isEmpty() ? out : with(out, floating)) : null;
    }

    /** Adds what floats: one list for each of its numbers. */
    private static byte @NotNull [] with(byte @NotNull [] piece, @NotNull List<int[]> floating) {
        int count = floating.size();
        byte[] all = Arrays.copyOf(piece, piece.length + count * floating.getFirst().length);
        for (int i = 0; i < count; i++) {
            int[] numbers = floating.get(i);
            for (int k = 0; k < numbers.length; k++) {
                all[piece.length + k * count + i] = (byte) numbers[k];
            }
        }
        return all;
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
            this.levels[level].set(x, z, four[2],
                    count == 0 ? 0 : red / count << 16 | green / count << 8 | blue / count);
            this.levels[level].setFloating(x, z, Floating.half(from.floating(x * 2, z * 2), from.floating(x * 2 + 1, z * 2),
                    from.floating(x * 2, z * 2 + 1), from.floating(x * 2 + 1, z * 2 + 1)));
        }
    }

    /** Looks at the heights around a place again, and notes where they are others, if somebody wants to know. */
    private void findTops(@NotNull Box changed, @Nullable List<int[]> different) {
        Box place = changed.grow(NEAR).in(this.all);
        int cells = this.size * this.size;
        int[] near = new int[TALLEST];
        boolean isOther = false;
        for (int z = place.z(); z < place.endZ(); z++) {
            Arrays.fill(near, 0);
            for (int x = -NEAR; x <= NEAR; x++) {
                count(near, place.x() + x, z, 1);
            }
            for (int x = place.x(); x < place.endX(); x++) {
                int left = LOW;
                int height = 0;
                while (left - near[height] >= 0) {
                    left -= near[height++];
                }
                int highest = Math.max(this.levels[0].height(x, z), Floating.top(this.levels[0].floating(x, z)));
                if (this.tops.setHighest(x, z, highest)) {
                    isOther = true;
                    note(different, z * this.size + x, highest / 2);
                }
                if (this.tops.setGround(x, z, height)) {
                    isOther = true;
                    note(different, cells + z * this.size + x, height / 2);
                }
                count(near, x - NEAR, z, -1);
                count(near, x + NEAR + 1, z, 1);
            }
        }
        if (isOther) {
            this.topsVersion++;
        }
    }

    private static void note(@Nullable List<int[]> different, int at, int height) {
        if (different != null) {
            different.add(new int[] {at, height & 255});
        }
    }

    private void count(int @NotNull [] near, int x, int z, int by) {
        int column = Math.min(this.size - 1, Math.max(0, x));
        for (int k = z - NEAR; k <= z + NEAR; k++) {
            near[this.levels[0].height(column, Math.min(this.size - 1, Math.max(0, k)))] += by;
        }
    }

    /** How many files of the first level are in memory. */
    int filesHere() {
        return this.levels[0].squaresHere();
    }

    /** The places in which any of these heights lie, as {@link Drawn#tops} names them. */
    public @NotNull List<Place> placesOf(@NotNull List<int[]> tops) {
        int cells = this.size * this.size;
        return tops.stream().map(top -> new Place(top[0] % this.size / GroundTops.WIDE + this.spotX / GroundTops.WIDE,
                top[0] % cells / this.size / GroundTops.WIDE + this.spotZ / GroundTops.WIDE)).distinct().toList();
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
        ByteBuffer all = ByteBuffer.allocate(places.size() * GroundTops.WIDE * GroundTops.WIDE * 2);
        for (Place place : places) {
            this.tops.writeTile(place.x() - this.spotX / GroundTops.WIDE, place.z() - this.spotZ / GroundTops.WIDE, all);
        }
        return Pack.zip(all.array());
    }

    /** How high the 8 x 8 blocks around this one are, or null where nothing is drawn. Any thread may ask. */
    public @Nullable Heights heightsAt(int x, int z) {
        int column = Math.floorDiv(x, Patch.Ground.SPOT) - this.spotX;
        int row = Math.floorDiv(z, Patch.Ground.SPOT) - this.spotZ;
        // Asking for the version first shows this thread all heights that were there before it
        int highest = this.topsVersion == 0 ? 0 : this.tops.highestAt(column, row);
        if (highest == 0) {
            return null;
        }
        int ground = this.tops.groundAt(column, row);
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
