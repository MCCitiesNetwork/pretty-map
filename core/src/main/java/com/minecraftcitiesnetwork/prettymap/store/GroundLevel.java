package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Box;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/**
 * One height and one colour per spot of a square, as the files of a level have them. Only some of these files are in memory. The others are read
 * when somebody asks for what is in them, and what was changed stays until {@link #write}.
 *
 * <p>Pieces have one more row around them, with what their neighbours hold there. Changing a spot leaves that behind: {@link #spread} brings it up to date.
 */
final class GroundLevel {

    private static final int CELLS = GroundPiece.CELLS;
    /** Spots of a file to each side. */
    static final int WIDE = CELLS * 2;
    private static final int PIECES = PieceStore.PIECES;

    /** The four pieces of a file. Those without anything in them are null. */
    private static final class File {

        private final GroundPiece[] pieces = new GroundPiece[PIECES];
        /** Those that came since the file was read or written, so that the rows around them are not known, one bit each. */
        private int fresh;
        private boolean isChanged;
        /** Whether it is not quite what lies on the disk. That can wait until something there changes. */
        private boolean isOther;
    }

    /** What to do when a file cannot be read. */
    interface Broken {

        /** Whether the file itself is broken or gone. Otherwise whoever needs it tries again later, such as when too many files are open. */
        boolean isBroken(@NotNull IOException problem);

        /**
         * Puts the land of a file there again, if anybody knows it. What lies around it comes afterwards, so nobody has to ask for that here.
         *
         * @param area what the file covers. All of it is empty by now, and broken again if this throws
         * @return whether it is there again
         */
        boolean mend(@NotNull Box area) throws IOException;
    }

    /** Stands for all files that are not there. Never changed. */
    private static final File NOTHING = new File();

    private final PieceStore store;
    private final int level;
    /** Where the square begins, in files. */
    private final int west;
    private final int north;
    private final int size;
    private final Box all;
    private final int most;
    private final Broken broken;
    /** Those in memory, and the one that nobody has asked for the longest comes first. */
    private final Map<Integer, File> files = new LinkedHashMap<>(16, 0.75F, true);
    /** Broken files whose land is there again, but that do not know yet what lies around them. Empty unless somebody works on them. */
    private final List<Integer> mended = new ArrayList<>();
    /** The one that was asked for last, as the next question is mostly about the same one. */
    private int lastPlace = -1;
    private File last = NOTHING;

    /**
     * @param west  where the square begins, in spots of this level, a multiple of 128
     * @param size  how many spots wide and long, a multiple of 128
     * @param most  how many files may be in memory, besides those that were changed
     */
    GroundLevel(@NotNull PieceStore store, int level, int west, int north, int size, int most, @NotNull Broken broken) {
        this.store = store;
        this.level = level;
        this.west = west / WIDE;
        this.north = north / WIDE;
        this.size = size;
        this.all = new Box(0, 0, size, size);
        this.most = most;
        this.broken = broken;
    }

    int size() {
        return this.size;
    }

    /** The spots that a file covers. */
    @NotNull Box areaOf(@NotNull PieceStore.Key file) {
        return new Box((file.x() - this.west) * WIDE, (file.z() - this.north) * WIDE, WIDE, WIDE);
    }

    private @NotNull PieceStore.Key keyOf(int place) {
        int wide = this.size / WIDE;
        return new PieceStore.Key(this.level, this.west + place % wide, this.north + place / wide);
    }

    /** The same for one of the numbers of {@link #filesIn}. */
    @NotNull Box areaOf(int file) {
        int wide = this.size / WIDE;
        return new Box(file % wide * WIDE, file / wide * WIDE, WIDE, WIDE);
    }

    private static int partOf(int x, int z) {
        return x / CELLS & 1 | (z / CELLS & 1) << 1;
    }

    private static int spotOf(int x, int z) {
        return (z % CELLS + 1) * GroundPiece.WIDE + x % CELLS + 1;
    }

    private @NotNull File file(int x, int z) {
        int place = z / WIDE * (this.size / WIDE) + x / WIDE;
        if (place != this.lastPlace) {
            File file = this.files.get(place);
            try {
                this.last = file == null ? read(place) : file;
            } catch (IOException ex) {
                // Or it would pass for empty land
                throw new UncheckedIOException(ex);
            }
            this.lastPlace = place;
        }
        return this.last;
    }

    private @NotNull File read(int place) throws IOException {
        PieceStore.Key key = keyOf(place);
        int there = this.store.stateOf(key).pieces();
        if (there == 0) {
            return NOTHING;
        }
        File file = new File();
        try {
            List<ByteBuffer> parts = this.store.parts(key);
            for (int k = 0; k < PIECES; k++) {
                if (parts.get(k).hasRemaining() != ((there >> k & 1) == 1)) {
                    throw new IOException("A file of the map is broken");
                }
                file.pieces[k] = (there >> k & 1) == 1 ? GroundPiece.of(parts.get(k)) : null;
            }
        } catch (IOException ex) {
            if (!this.broken.isBroken(ex)) {
                throw ex;
            }
            this.store.discard(key);
            return mend(place);
        }
        clearBeyond(file, areaOf(key));
        this.files.put(place, file);
        return file;
    }

    /**
     * Makes a file again that cannot be read. Those beside it may be broken as well, and those beside them. So whoever comes here first
     * goes through all of them one by one: calls within calls for each would need more room than a thread has.
     */
    private @NotNull File mend(int place) throws IOException {
        // Stays until it is written, so that nobody reads it again
        File file = new File();
        file.isChanged = true;
        this.files.put(place, file);
        boolean isFirst = this.mended.isEmpty();
        this.mended.add(place);
        int done = 0;
        try {
            boolean isThere = this.broken.mend(areaOf(place));
            for (; isFirst && done < this.mended.size(); done++) {
                if (isThere) {
                    Box area = areaOf(this.mended.get(done));
                    // Adds those that turn out to be broken to the list
                    bringToChange(area);
                    spread(area);
                }
            }
        } finally {
            if (isFirst) {
                // Those that are not done would pass for empty land the next time
                this.mended.subList(done, this.mended.size()).forEach(this.files::remove);
                this.mended.clear();
                forgetLast();
            }
        }
        return file;
    }

    /** Brings a place only for as long as this takes. What was in memory before or is changed by then stays. */
    void with(@NotNull Box place, @NotNull Runnable reader) throws IOException {
        List<Integer> others = filesIn(place).stream().filter(file -> !this.files.containsKey(file)).toList();
        bring(place);
        reader.run();
        others.stream().filter(file -> this.files.containsKey(file) && !this.files.get(file).isChanged).forEach(this.files::remove);
        forgetLast();
    }

    /** Beyond the square there may have been land when it was another one. */
    private void clearBeyond(@NotNull File file, @NotNull Box area) {
        if (area.grow(1).in(this.all).equals(area.grow(1))) {
            return;
        }
        for (int k = 0; k < PIECES; k++) {
            int west = area.x() + (k & 1) * CELLS - 1;
            int north = area.z() + (k >> 1) * CELLS - 1;
            for (int spot = 0; spot < GroundPiece.SPOTS && file.pieces[k] != null; spot++) {
                if (!holds(west + spot % GroundPiece.WIDE, north + spot / GroundPiece.WIDE)) {
                    file.isOther |= file.pieces[k].set(spot, 0, 0, 0);
                }
            }
        }
    }

    private boolean holds(int x, int z) {
        return x >= 0 && z >= 0 && x < this.size && z < this.size;
    }

    /** The numbers of all files that hold any spot of a place, and maybe of what lies around it. */
    @NotNull List<Integer> filesIn(@NotNull Box place) {
        Box files = place.in(this.all).onMultiplesOf(WIDE).dividedBy(WIDE);
        List<Integer> numbers = new ArrayList<>(files.columns());
        for (int i = 0; i < files.columns(); i++) {
            numbers.add((files.z() + i / files.wide()) * (this.size / WIDE) + files.x() + i % files.wide());
        }
        return numbers;
    }

    /** Has all of a place in memory until {@link #forgetSome}, so that changing it cannot fail halfway. */
    void bring(@NotNull Box place) throws IOException {
        try {
            for (int file : filesIn(place)) {
                file(file % (this.size / WIDE) * WIDE, file / (this.size / WIDE) * WIDE);
            }
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }

    /** The same for a place that is about to change, with all that {@link #spread} looks at then. */
    void bringToChange(@NotNull Box place) throws IOException {
        bring(place.grow(1));
        Box pieces = place.grow(1).in(this.all).onMultiplesOf(CELLS).dividedBy(CELLS);
        for (int i = 0; i < pieces.columns(); i++) {
            int x = (pieces.x() + i % pieces.wide()) * CELLS;
            int z = (pieces.z() + i / pieces.wide()) * CELLS;
            File file = file(x, z);
            Box piece = new Box(x, z, CELLS, CELLS);
            if (file.pieces[partOf(x, z)] == null ? piece.meets(place) : (file.fresh >> partOf(x, z) & 1) == 1) {
                // Nobody knows yet what lies around it
                bring(piece.grow(1));
            }
        }
    }

    /** 0 where there is nothing. */
    int height(int x, int z) {
        GroundPiece piece = file(x, z).pieces[partOf(x, z)];
        return piece == null ? 0 : piece.height(spotOf(x, z));
    }

    int colour(int x, int z) {
        GroundPiece piece = file(x, z).pieces[partOf(x, z)];
        return piece == null ? 0 : piece.colour(spotOf(x, z));
    }

    /** As {@link com.minecraftcitiesnetwork.prettymap.city.Floating} packs it, or 0. */
    long floating(int x, int z) {
        GroundPiece piece = file(x, z).pieces[partOf(x, z)];
        return piece == null ? 0 : piece.floating(spotOf(x, z));
    }

    /** Returns whether the spot was different before. */
    boolean set(int x, int z, int height, int colour, long floating) {
        File file = file(x, z);
        int part = partOf(x, z);
        if (file.pieces[part] == null) {
            if (height == 0) {
                return false;
            }
            if (file == NOTHING) {
                file = new File();
                this.files.put(this.lastPlace, file);
                this.last = file;
            }
            file.pieces[part] = new GroundPiece();
            file.fresh |= 1 << part;
        }
        boolean isOther = file.pieces[part].set(spotOf(x, z), height, colour, floating);
        file.isChanged |= isOther;
        return isOther;
    }

    /** Tells the pieces around a place what is there now, and new pieces what lies around them. */
    void spread(@NotNull Box place) {
        Box pieces = place.grow(1).in(this.all).onMultiplesOf(CELLS).dividedBy(CELLS);
        for (int i = 0; i < pieces.columns(); i++) {
            int west = (pieces.x() + i % pieces.wide()) * CELLS;
            int north = (pieces.z() + i / pieces.wide()) * CELLS;
            File file = file(west, north);
            int part = partOf(west, north);
            file.isChanged |= file.isOther;
            if (file.pieces[part] == null) {
                continue;
            }
            Box around = new Box(west - 1, north - 1, GroundPiece.WIDE, GroundPiece.WIDE);
            Box other = ((file.fresh >> part & 1) == 1 ? around : around.in(place)).in(this.all);
            for (int k = 0; k < other.columns(); k++) {
                int x = other.x() + k % other.wide();
                int z = other.z() + k / other.wide();
                int spot = (z - north + 1) * GroundPiece.WIDE + x - west + 1;
                if (GroundPiece.isInside(spot)) {
                    // On to the last one of these in this row
                    k += Math.min(west + CELLS, other.endX()) - 1 - x;
                    continue;
                }
                file.isChanged |= file.pieces[part].set(spot, height(x, z), colour(x, z), floating(x, z));
            }
            file.fresh &= ~(1 << part);
        }
    }

    /**
     * Writes the files that are not on the disk as they are now. {@link #spread} has to come first.
     *
     * @param isLater says by what a file covers whether more of it is about to change. It then stays until that has happened: new pieces
     *                there do not know yet what lies around them, and no file has to be written twice
     * @param written gets the files that are different now
     */
    void write(@NotNull Predicate<Box> isLater, @NotNull List<PieceStore.Key> written) throws IOException {
        List<Integer> numbers = this.files.entrySet().stream().filter(file -> file.getValue().isChanged).map(Map.Entry::getKey)
                .filter(number -> !isLater.test(areaOf(number))).sorted().toList();
        for (int number : numbers) {
            File file = this.files.get(number);
            ByteBuffer[] parts = new ByteBuffer[PIECES];
            for (int k = 0; k < PIECES; k++) {
                parts[k] = file.pieces[k] == null ? null : file.pieces[k].content();
            }
            if (this.store.put(keyOf(number), parts)) {
                written.add(keyOf(number));
            }
            for (int k = 0; k < PIECES; k++) {
                file.pieces[k] = parts[k] == null ? null : file.pieces[k];
            }
            file.isChanged = false;
            file.isOther = false;
        }
    }

    /** Lets go of files until there are no more than there may be. Their land comes back once somebody asks for it. */
    void forgetSome() {
        forgetUntil(this.most);
    }

    /** Lets go of all files that were not changed. */
    void forgetAll() {
        forgetUntil(0);
    }

    private void forgetUntil(int most) {
        Iterator<File> oldest = this.files.values().iterator();
        while (this.files.size() > most && oldest.hasNext()) {
            if (!oldest.next().isChanged) {
                oldest.remove();
            }
        }
        forgetLast();
    }

    private void forgetLast() {
        this.lastPlace = -1;
        this.last = NOTHING;
    }

    /** How many files are in memory. */
    int filesHere() {
        return this.files.size();
    }
}
