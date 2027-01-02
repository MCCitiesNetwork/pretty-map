package com.minecraftcitiesnetwork.prettymap.store;

import com.google.gson.stream.JsonReader;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files the page loads. Each holds four neighbouring pieces, as the page always needs those together. Those of props are so small
 * that all of them lie in one file on the disk. One thread writes, and any may read.
 */
public final class PieceStore {

    private static final int NUMBERS = 4;
    private static final int LEVELS = Picture.LAST + 1;
    /** So many blocks wide are the squares in which the list of those comes, as wide as a file of the coarsest level. */
    private static final int PART = 8192;
    private static final int MOST_AT_ONCE = Integer.getInteger("prettymap.files-at-once", 100_000);
    /** In the list, the highest version so far, and the files of each level. */
    private static final String VERSION = "version";
    private static final String FILES = "files";
    private static final int HEAD = 16;
    /** In each file. */
    static final int PIECES = 4;
    /** The first line of the list of loose files. Without it, all were packed by an older version, and not as small as they get. */
    private static final String PACKING = "packing 4\n";
    /**
     * Up to this level files are packed by {@link Squeezer}. The pictures of those above would take 4 to 7 % longer to read, for a hundredth of
     * the map.
     */
    private static final int SQUEEZED = Picture.FIRST;
    /** Only pieces of this level are packed by {@link Guesser}. In the others most cells have a colour of their own, which nobody can guess. */
    private static final int GUESSED = 0;
    /** Disks give files whole blocks of so many bytes. A gzip is quicker to read, so it stays unless a block is saved. */
    private static final int BLOCK = 4096;
    /**
     * Where a guessed file takes fewer blocks of the disk than this share of the gzip of Java, nobody looks for a smaller one. {@link Squeezer} makes a
     * quarter of all files smaller than that, but then guessing them was still better.
     */
    private static final double SMALLEST = 0.9;
    /** The level of props. A file there has some hundred bytes, and each would take a whole block. */
    private static final int TOGETHER = 7;
    /** What the page needs only near by: real blocks and what stands there, and fine cells. Nearly all files are of these. */
    private static final List<Integer> IN_PARTS = List.of(0, 1, 2, TOGETHER);
    /** The file of props is written as a whole again after so many milliseconds at the earliest. */
    private static final long SHORTEN_EVERY = 600_000;
    private static final Pattern LOOSE_PROPS = Pattern.compile("(-?\\d+)_(-?\\d+)\\.gz");
    private static final Pattern LOOSE = Pattern.compile("(\\d+)/(-?\\d+)_(-?\\d+)");
    private static final int MOST_LOOSE = 20_000;
    /** After the server was killed, versions go on this much higher, in case some were given out that nobody noted. */
    private static final int LEAP = 1000;
    /** Pages multiply versions by 16, and are quicker as long as that fits into 31 bits. */
    private static final int HIGHEST_START = 1 << 26;

    /** Which file: its level and place. Four pieces lie in it, at twice that place and one further. */
    public record Key(int level, int x, int z) {
    }

    /** How a file is now. @param pieces which of the four there are, one bit each; 0 when the file is gone */
    public record State(@NotNull Key key, int pieces, int version) {
    }

    /** What packs and unpacks files. */
    private record Tools(@NotNull Packer packer, @NotNull Dense dense, @NotNull Guesser guesser) {
    }

    private static final ByteBuffer NOTHING = ByteBuffer.allocate(0);

    /** A piece of a file, or nothing when it has no length. */
    private record Part(byte @NotNull [] from, int start, int length) {

        private static final Part NONE = new Part(new byte[0], 0, 0);

        private static @NotNull Part of(@Nullable ByteBuffer content) {
            return content == null ? NONE : new Part(content.array(), content.arrayOffset(), content.limit());
        }
    }

    private final Path folder;
    /** All files of props, packed as if each lay there on its own. */
    private final NoteFile together;
    private long shortened;
    private final FileBook entries = new FileBook(LEVELS);
    private final Steps<Key> steps = new Steps<>();
    /** Files that changed since the list was last written. */
    private final Journal journal;
    private volatile int version;
    /** The same, but only once the file is really there: what the list may promise. */
    private volatile int settled;
    /** Large, so they are here only from the first file until {@link #relax}. */
    private @Nullable Tools tools;
    /** The file that is being packed as {@link Guesser} writes it, or null when it cannot. */
    private byte[] guessed;
    /** Files that are not as small as they get. */
    private final LooseFiles<Key> loose = new LooseFiles<>(new LooseFiles.Source<>() {

        @Override
        public @Nullable ByteBuffer open(@NotNull Key key) throws IOException {
            return openLoose(key);
        }

        @Override
        public long size(@NotNull Key key) throws IOException {
            byte[] note = key.level == TOGETHER ? content(key) : null;
            return note == null ? Files.size(file(key)) : note.length;
        }

        @Override
        public void write(@NotNull Key key, byte @NotNull [] content) throws IOException {
            PieceStore.this.write(key, content);
        }

        @Override
        public byte @NotNull [] smallest(@NotNull Key key, byte @NotNull [] zipped) {
            return key.level == GUESSED ? better(zipped) : zipped;
        }
    });
    /** The last file as it was, and as it is now. Kept, as such large arrays are work for the garbage collector. */
    private ByteBuffer old = NOTHING;
    private ByteBuffer fresh = NOTHING;
    /** A file just as it was on disk. */
    private ByteBuffer unzipped = NOTHING;
    /** How many more there are, which the book knows. */
    private int waiting;
    /** Files that were noted before the server was killed. Nobody knows whether they came to the disk. */
    private final Set<Key> unsure = new HashSet<>();
    private final Object listLock = new Object();
    /** Counts changes of the list. Guarded by the lock, as is the list. */
    private int listChanges;
    /** The lists as they are now, once somebody has asked for them. */
    private byte[] list;
    private byte[] roughList;
    private final int mostAtOnce;
    private final int mostLoose;
    /** What {@link #firstOf} has found since the last change. */
    private final Map<First, List<State>> first = new HashMap<>();

    private record First(int level, int most) {
    }

    public PieceStore(@NotNull Path folder) throws IOException {
        this(folder, MOST_AT_ONCE, MOST_LOOSE);
    }

    /**
     * @param mostAtOnce with more files than this pages get the list in parts
     * @param mostLoose so many files that are not as small as they get are in memory at once
     */
    PieceStore(@NotNull Path folder, int mostAtOnce, int mostLoose) throws IOException {
        this.folder = folder;
        this.mostAtOnce = mostAtOnce;
        this.mostLoose = mostLoose;
        this.journal = new Journal(folder.resolve("list.log"), 5);
        this.together = new NoteFile(folder.resolve("props.log"));
        if (Files.exists(listFile())) {
            read(Files.readAllBytes(listFile()));
        }
        String loose = Files.exists(looseFile()) ? Files.readString(looseFile()) : "";
        if (loose.startsWith(PACKING)) {
            Matcher keys = LOOSE.matcher(loose);
            while (keys.find()) {
                addLoose(new Key(Integer.parseInt(keys.group(1)), Integer.parseInt(keys.group(2)), Integer.parseInt(keys.group(3))), 0);
            }
        } else {
            forEach(key -> addLoose(key, 0));
        }
        List<int[]> notes = this.journal.read();
        boolean wasKilled = !notes.isEmpty();
        // Versions begin at 1. A power cut can leave zeros, which would say that the file in the middle of the map is gone
        notes.removeIf(note -> note[4] <= 0);
        for (int[] note : notes) {
            Key key = new Key(note[0], note[1], note[2]);
            this.version = Math.max(this.version, note[4]);
            this.unsure.add(key);
            if (note[3] == 0) {
                // While the book still has it, which knows whether it counts as waiting
                dropLoose(key);
                this.entries.remove(key);
            } else {
                this.entries.put(key, new FileBook.Entry(note[3], note[4], true, true));
                addLoose(key, 0);
            }
        }
        if (wasKilled) {
            this.version += LEAP;
        }
        if (this.version == 0) {
            // Somebody may have deleted the map that was here, and browsers still keep its files under their versions
            this.version = ThreadLocalRandom.current().nextInt(1, HIGHEST_START);
        }
        this.settled = this.version;
        takeLooseProps();
        for (ChunkPlace place : this.together.places()) {
            // Such as after a kill, as the journal hears of it first when something goes
            if (!this.entries.has(new Key(TOGETHER, place.x(), place.z()))) {
                this.together.remove(place);
            }
        }
    }

    /** Throws all files away. */
    public void clear() throws IOException {
        Files.deleteIfExists(listFile());
        List<Key> all = new ArrayList<>(this.entries.size());
        forEach(all::add);
        for (Key key : all) {
            if (key.level != TOGETHER) {
                Files.deleteIfExists(file(key));
            }
        }
        this.together.clear();
        this.entries.clear();
        this.loose.clear();
        this.waiting = 0;
        this.unsure.clear();
        Files.deleteIfExists(looseFile());
        forgetList();
        this.journal.clear();
    }

    private @NotNull Tools tools() {
        if (this.tools == null) {
            this.tools = new Tools(new Packer(), new Dense(), new Guesser());
        }
        return this.tools;
    }

    /** Gives back the memory that only reading and writing files needs. The next file brings it again. */
    public void relax() {
        if (this.tools != null) {
            this.tools.packer.close();
            this.tools = null;
        }
        this.steps.relax();
        this.old = NOTHING;
        this.fresh = NOTHING;
        this.unzipped = NOTHING;
    }

    /**
     * Files that were written after the list was last saved, when the server was killed since. What is made of them may be behind.
     * The journal knows them until the list is saved, so whoever makes that new has to do it before: another kill may come sooner.
     */
    public @NotNull Set<Key> unsure() {
        return this.unsure;
    }

    /** Forgets what is in a file that cannot be read, so that the next one to write it need not read it. It keeps its version until then. */
    void discard(@NotNull Key key) throws IOException {
        dropLoose(key);
        delete(key);
    }

    /** Before version 0.2.0 each file of props lay on its own. After a kill in between, those that are in the one file already count. */
    private void takeLooseProps() throws IOException {
        Path folder = this.folder.resolve(String.valueOf(TOGETHER));
        if (!Files.isDirectory(folder)) {
            return;
        }
        Map<ChunkPlace, byte[]> taken = new HashMap<>();
        // Also those that nobody knows any more
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder)) {
            for (Path file : all) {
                Matcher name = LOOSE_PROPS.matcher(file.getFileName().toString());
                files.add(file);
                if (name.matches()) {
                    ChunkPlace place = new ChunkPlace(Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2)));
                    if (this.together.note(place) == null) {
                        taken.put(place, Files.readAllBytes(file));
                    }
                }
            }
        }
        if (!taken.isEmpty()) {
            this.together.put(taken);
        }
        for (Path file : files) {
            Files.delete(file);
        }
        Files.delete(folder);
    }

    /** Files of props that the list knows and the disk does not. As all lie in one file, a damaged spot there can cost several. */
    public @NotNull List<Key> lostProps() {
        return filesOf(TOGETHER).stream().map(State::key).filter(key -> this.together.note(new ChunkPlace(key.x, key.z)) == null).toList();
    }

    /** A file just as it is on the disk, or null when it is not there. */
    private byte @Nullable [] content(@NotNull Key key) throws IOException {
        if (key.level == TOGETHER) {
            return this.together.note(new ChunkPlace(key.x, key.z));
        }
        try {
            return Files.readAllBytes(file(key));
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    private void write(@NotNull Key key, byte @NotNull [] content) throws IOException {
        if (key.level == TOGETHER) {
            this.together.put(new ChunkPlace(key.x, key.z), content);
        } else {
            Pack.write(file(key), content);
        }
    }

    private void delete(@NotNull Key key) throws IOException {
        if (key.level == TOGETHER) {
            this.together.remove(new ChunkPlace(key.x, key.z));
        } else {
            Files.deleteIfExists(file(key));
        }
    }

    private @NotNull Path listFile() {
        return this.folder.resolve("list.gz");
    }

    private @NotNull Path looseFile() {
        return this.folder.resolve("loose.txt");
    }

    /** Number by number: as a tree of objects the list of a large world would take more memory than most servers have. */
    private void read(byte @NotNull [] zipped) throws IOException {
        try (JsonReader in = new JsonReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(zipped), 1 << 16), StandardCharsets.UTF_8))) {
            in.beginObject();
            while (in.hasNext()) {
                String name = in.nextName();
                switch (name) {
                    case VERSION -> this.version = in.nextInt();
                    case FILES -> {
                        in.beginObject();
                        while (in.hasNext()) {
                            readColumns(Integer.parseInt(in.nextName()), in);
                        }
                        in.endObject();
                    }
                    default -> readRows(Integer.parseInt(name), in);
                }
            }
            in.endObject();
        }
    }

    private void readColumns(int level, @NotNull JsonReader in) throws IOException {
        in.beginArray();
        int[][] columns = {numbers(in), numbers(in), numbers(in), numbers(in)};
        in.endArray();
        int x = 0;
        int z = 0;
        int version = 0;
        for (int i = 0; i < columns[0].length; i++) {
            x += columns[0][i];
            z += columns[1][i];
            version += columns[3][i];
            this.entries.put(new Key(level, x, z), new FileBook.Entry(columns[2][i], version, true, true));
        }
    }

    /**
     * The list as it was written before it had columns: all numbers of a file, and then those of the next. The oldest
     * ones do not say which version was the highest.
     */
    private void readRows(int level, @NotNull JsonReader in) throws IOException {
        int[] numbers = numbers(in);
        for (int i = 0; i + NUMBERS <= numbers.length; i += NUMBERS) {
            this.entries.put(new Key(level, numbers[i], numbers[i + 1]), new FileBook.Entry(numbers[i + 2], numbers[i + 3], true, true));
            this.version = Math.max(this.version, numbers[i + 3]);
        }
    }

    private static int @NotNull [] numbers(@NotNull JsonReader in) throws IOException {
        int[] numbers = new int[64];
        int count = 0;
        in.beginArray();
        while (in.hasNext()) {
            numbers = count == numbers.length ? Arrays.copyOf(numbers, count * 2) : numbers;
            numbers[count++] = in.nextInt();
        }
        in.endArray();
        return Arrays.copyOf(numbers, count);
    }

    /** The highest version that any file has. */
    public int version() {
        return this.version;
    }

    /** Which pieces go into which file. */
    static @NotNull Map<Key, List<Piece>> files(@NotNull Collection<Piece> pieces) {
        Map<Key, List<Piece>> files = new LinkedHashMap<>();
        for (Piece piece : pieces) {
            files.computeIfAbsent(new Key(piece.level(), piece.x() >> 1, piece.z() >> 1), key -> new ArrayList<>())
                    .add(piece);
        }
        return files;
    }

    /** Which of the four in its file a piece is. */
    static int partOf(@NotNull Piece piece) {
        return piece.x() & 1 | (piece.z() & 1) << 1;
    }

    /** What is in a file with these four pieces, before it is packed. It lies in the same memory when there is room. */
    static @NotNull ByteBuffer join(@Nullable ByteBuffer @NotNull [] parts, @NotNull ByteBuffer room) {
        return join(Arrays.stream(parts).map(Part::of).toArray(Part[]::new), room);
    }

    private static @NotNull ByteBuffer join(@NotNull Part @NotNull [] parts, @NotNull ByteBuffer room) {
        ByteBuffer content = Packer.room(room, HEAD + Arrays.stream(parts).mapToInt(Part::length).sum());
        for (Part part : parts) {
            content.putInt(part.length);
        }
        for (Part part : parts) {
            content.put(part.from, part.start, part.length);
        }
        return content.rewind();
    }

    /** Puts freshly drawn pieces in place of the old ones. Returns which files are different now. */
    public @NotNull List<Key> put(@NotNull Collection<Piece> pieces) throws IOException {
        return put(pieces, Map.of());
    }

    /** @param packed what {@link EarlyPacker} made of the same pieces */
    public @NotNull List<Key> put(@NotNull Collection<Piece> pieces, @NotNull Map<Key, byte[]> packed) throws IOException {
        List<Key> changed = new ArrayList<>();
        for (Map.Entry<Key, List<Piece>> file : files(pieces).entrySet()) {
            boolean isThere = load(file.getKey());
            Part[] parts = split(isThere);
            for (Piece piece : file.getValue()) {
                parts[partOf(piece)] = Part.of(piece.content());
            }
            if (put(file.getKey(), isThere, parts, packed.get(file.getKey()))) {
                changed.add(file.getKey());
            }
        }
        return changed;
    }

    /** Takes some of the four pieces out of a file, one bit each. Returns whether anything is different now. */
    public boolean remove(@NotNull Key key, int pieces) throws IOException {
        FileBook.Entry entry = this.entries.get(key);
        if (entry == null) {
            return false;
        }
        // Without reading what goes as a whole, which may be broken
        boolean isRead = (entry.pieces() & ~pieces) != 0 && load(key);
        Part[] parts = split(isRead);
        for (int i = 0; i < 4; i++) {
            parts[i] = (pieces >> i & 1) == 1 ? Part.NONE : parts[i];
        }
        return put(key, isRead, parts, null);
    }

    /** Returns whether anything is different now. */
    public boolean put(@NotNull Key key, @Nullable ByteBuffer @NotNull [] parts) throws IOException {
        return put(key, loadIfWhole(key), Arrays.stream(parts).map(Part::of).toArray(Part[]::new), null);
    }

    /** As {@link #load}, for whoever can do without what was there. A broken file counts as none, or nobody could ever write it again. */
    private boolean loadIfWhole(@NotNull Key key) throws IOException {
        try {
            return load(key);
        } catch (FileSystemException ex) {
            // It may be a whole one that only cannot be opened right now
            throw ex;
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @param isThere whether there is a file already, which was loaded just before
     * @param packed  the file, or null when it has to be packed here
     */
    private boolean put(@NotNull Key key, boolean isThere, @NotNull Part @NotNull [] parts, byte @Nullable [] packed) throws IOException {
        int pieces = 0;
        for (int i = 0; i < 4; i++) {
            pieces |= parts[i].length == 0 ? 0 : 1 << i;
        }
        FileBook.Entry was = this.entries.get(key);
        if (pieces == 0) {
            if (was == null) {
                return false;
            }
            this.journal.add(key.level, key.x, key.z, 0, ++this.version);
            dropLoose(key);
            this.entries.remove(key);
            this.settled = this.version;
            forgetList();
            delete(key);
            return true;
        }
        ByteBuffer content = join(parts, this.fresh);
        this.fresh = content;
        if (was != null && isThere && was.isWritten() && this.old.equals(content)) {
            return false;
        }
        FileBook.Entry now = new FileBook.Entry(pieces, this.version + 1, true, false);
        byte[] zipped = packed == null ? tools().packer.zip(content, true) : packed;
        if (was != null && isThere) {
            // New land is mostly written several times before anybody looks at it
            if (was.isKnown() || this.steps.leadTo(key, was.version())) {
                this.steps.add(key, was.version(), now.version(), this.old, content);
            }
            this.entries.put(key, new FileBook.Entry(was.pieces(), was.version(), false, true));
        }
        // Noted first: a version that was given out once must never stand for other content
        this.journal.add(key.level, key.x, key.z, pieces, now.version());
        this.version = now.version();
        dropLoose(key);
        write(key, zipped);
        this.entries.put(key, now);
        addLoose(key, System.currentTimeMillis());
        this.settled = now.version();
        forgetList();
        return true;
    }

    /** How many files wait until there is room for them in memory. */
    int countWaiting() {
        return this.waiting;
    }

    /**
     * Goes on for some milliseconds to pack files as small as they get, those that are not and did not change for a while. Their pieces are
     * then written in the dense way. They show the same, so their versions stay. Then the file of props forgets what counts no more.
     *
     * @return whether there was one, so that there may be more
     */
    public boolean tidy(long now) throws IOException {
        if (this.loose.count() == 0 && this.waiting > 0) {
            for (Key key : this.entries.waiting(this.mostLoose)) {
                this.entries.takeWaiting(key);
                this.waiting--;
                this.loose.add(key, 0);
            }
        }
        if (this.loose.goOn(now)) {
            return true;
        }
        if (now - this.shortened < SHORTEN_EVERY) {
            return false;
        }
        this.shortened = now;
        return this.together.shorten();
    }

    /** Only so many stand in a list with the time. The book says which others wait, as in a large world these may be a million. */
    private void addLoose(@NotNull Key key, long now) {
        if (this.loose.count() < this.mostLoose || this.loose.holds(key)) {
            dropLoose(key);
            this.loose.add(key, now);
        } else {
            this.loose.remove(key);
            this.waiting += this.entries.letWait(key) ? 1 : 0;
        }
    }

    private void dropLoose(@NotNull Key key) {
        this.loose.remove(key);
        this.waiting -= this.entries.takeWaiting(key) ? 1 : 0;
    }

    /** What is to be in a file, or null when it need not be packed again. */
    private @Nullable ByteBuffer openLoose(@NotNull Key key) throws IOException {
        byte[] zipped = this.entries.has(key) ? content(key) : null;
        if (zipped == null) {
            return null;
        }
        if (key.level == GUESSED) {
            return openBlocks(key, zipped);
        }
        boolean isSqueezed = key.level <= SQUEEZED;
        if (Packer.isPacked(zipped, isSqueezed ? Packer.SQUEEZED : Packer.SMALL)) {
            return null;
        }
        this.unzipped = tools().packer.unzip(zipped, this.unzipped);
        if (!isSqueezed) {
            // Quick enough to do at once
            write(key, tools().packer.zip(this.unzipped, false));
            return null;
        }
        return Dense.isFor(key.level) ? tools().dense.shrink(this.unzipped) : this.unzipped;
    }

    /** The same for real blocks, which may take less room without gzip. */
    private @Nullable ByteBuffer openBlocks(@NotNull Key key, byte @NotNull [] zipped) throws IOException {
        if (Guesser.isGuessed(zipped) || Packer.isPacked(zipped, Packer.SMALLEST)) {
            return null;
        }
        this.unzipped = tools().packer.unzip(zipped, this.unzipped);
        this.guessed = tools().guesser.pack(tools().dense.widen(this.unzipped));
        if (Packer.isPacked(zipped, Packer.SQUEEZED)) {
            write(key, better(zipped));
            return null;
        }
        ByteBuffer small = tools().dense.shrink(this.unzipped);
        if (this.guessed != null && blocks(this.guessed.length) < blocks(tools().packer.zip(small, false).length * SMALLEST)) {
            // A smaller gzip would hardly ever win, and looking for it takes longer than all of this
            write(key, this.guessed);
            return null;
        }
        return small;
    }

    /** The gzip of a file, or what {@link Guesser} made of it when that takes less room on the disk. */
    private byte @NotNull [] better(byte @NotNull [] zipped) {
        if (this.guessed != null && blocks(this.guessed.length) < blocks(zipped.length)) {
            return this.guessed;
        }
        Packer.note(zipped, Packer.SMALLEST);
        return zipped;
    }

    private static int blocks(double bytes) {
        return (int) Math.ceil(bytes / BLOCK);
    }

    /** Gets what is in a file now, with all pieces in the plain way. Returns false when there is none. */
    private boolean load(@NotNull Key key) throws IOException {
        byte[] file = this.entries.has(key) ? content(key) : null;
        if (file == null) {
            return false;
        }
        if (Guesser.isGuessed(file)) {
            this.old = tools().guesser.unpack(file, this.unzipped);
            this.unzipped = this.old;
            return true;
        }
        this.unzipped = tools().packer.unzip(file, this.unzipped);
        if (!this.unzipped.hasRemaining()) {
            // Nobody writes such a file, but older versions packed one again like this that ended in zeros
            throw new IOException("A file of the map is broken");
        }
        this.old = Dense.isFor(key.level) ? tools().dense.widen(this.unzipped) : this.unzipped;
        return true;
    }

    /** The four pieces of a file, empty where there is none. Only good until the next file is read or written. */
    @NotNull List<ByteBuffer> parts(@NotNull Key key) throws IOException {
        return Arrays.stream(split(load(key))).map(part -> ByteBuffer.wrap(part.from, part.start, part.length).slice()).toList();
    }

    /** The four pieces of the file that was loaded last. */
    private @NotNull Part @NotNull [] split(boolean isThere) {
        Part[] parts = new Part[4];
        int from = HEAD;
        for (int i = 0; i < 4; i++) {
            int length = isThere ? this.old.getInt(i * 4) : 0;
            parts[i] = length == 0 ? Part.NONE : new Part(this.old.array(), from, length);
            from += length;
        }
        return parts;
    }

    private @NotNull Path file(@NotNull Key key) {
        return this.folder.resolve(key.level + "/" + key.x + "_" + key.z + ".gz");
    }

    /** All files of a level as they are now, from the west to the east. Any thread may ask. */
    public @NotNull List<State> filesOf(int level) {
        List<State> files = new ArrayList<>();
        this.entries.visit(level, (x, z, pieces, version) -> files.add(new State(new Key(level, x, z), pieces, version)));
        return files;
    }

    /** How many files of a level there are. Any thread may ask. */
    public int countOf(int level) {
        return this.entries.count(level);
    }

    /** How many blocks wide the files of a level are. */
    public static int blocksOf(int level) {
        return 2 * Piece.CELLS << (level == TOGETHER ? 0 : level < Picture.FIRST ? level : level - Picture.FIRST + 2);
    }

    private void forEach(@NotNull Consumer<Key> take) {
        for (int level = 0; level < LEVELS; level++) {
            int of = level;
            this.entries.visit(level, (x, z, pieces, version) -> take.accept(new Key(of, x, z)));
        }
    }

    /** So many of them at most. It remembers them, as every visitor needs some and a large world has many files to go through. */
    public @NotNull List<State> firstOf(int level, int most) {
        First wanted = new First(level, most);
        int from;
        synchronized (this.listLock) {
            List<State> known = this.first.get(wanted);
            if (known != null) {
                return known;
            }
            from = this.listChanges;
        }
        List<State> now = filesOf(level).stream().limit(most).toList();
        synchronized (this.listLock) {
            if (from == this.listChanges) {
                this.first.put(wanted, now);
            }
        }
        return now;
    }

    public @NotNull State stateOf(@NotNull Key key) {
        FileBook.Entry entry = this.entries.get(key);
        return entry == null ? new State(key, 0, 0) : new State(key, entry.pieces(), entry.version());
    }

    /**
     * A file for a page, or null when there is none.
     *
     * @param wanted the version it asks for, or -1
     * @param has    the version it has already, or -1. The answer may then be only what is different
     */
    public @Nullable MapFile read(@NotNull Key key, long wanted, long has) throws IOException {
        // Noted first, or the next version may come without the step that leads there
        FileBook.Entry before = this.entries.know(key);
        byte[] steps = has < 0 ? null : this.steps.between(key, has, wanted);
        if (steps != null) {
            return new MapFile(steps, true);
        }
        byte[] content = content(key);
        return content == null ? null : new MapFile(content, before != null && before.isWritten() && before.version() == wanted
                && before.equals(this.entries.get(key)));
    }

    /** The list of all files, packed. */
    public byte @NotNull [] list() throws IOException {
        int from;
        // Asked for first, so that the list never claims to be newer than it is
        int version = this.settled;
        synchronized (this.listLock) {
            if (this.list != null) {
                return this.list;
            }
            from = this.listChanges;
        }
        byte[] now = list(version, "", IntStream.range(0, LEVELS), this.entries::visit);
        synchronized (this.listLock) {
            if (from == this.listChanges) {
                this.list = now;
            }
        }
        return now;
    }

    /**
     * What the page loads first: the same, or of a large world only the files of what is seen from afar. Then {@link #partOfList} has the others, as
     * nobody looks at a million of them from near by.
     */
    public byte @NotNull [] listForPages() throws IOException {
        if (this.entries.size() <= this.mostAtOnce) {
            return list();
        }
        int from;
        int version = this.settled;
        synchronized (this.listLock) {
            if (this.roughList != null) {
                return this.roughList;
            }
            from = this.listChanges;
        }
        byte[] now = list(version, ",\"parts\":" + PART, IntStream.range(0, LEVELS).filter(level -> !IN_PARTS.contains(level)), this.entries::visit);
        synchronized (this.listLock) {
            if (from == this.listChanges) {
                this.roughList = now;
            }
        }
        return now;
    }

    /** The files that {@link #listForPages} leaves out, in a square of {@link #PART} blocks. Its place is in such squares. */
    public byte @NotNull [] partOfList(int x, int z) throws IOException {
        return list(this.settled, "", IN_PARTS.stream().mapToInt(Integer::intValue), (level, visit) -> {
            int wide = PART / blocksOf(level);
            this.entries.visit(level, x * wide, z * wide, wide, visit);
        });
    }

    /** Goes through files of a level. */
    @FunctionalInterface
    private interface Some {

        void visit(int level, @NotNull FileBook.Visit visit);
    }

    /** @param more what else the page has to know */
    private static byte @NotNull [] list(int version, @NotNull String more, @NotNull IntStream levels, @NotNull Some files) throws IOException {
        // Not only for pages: the highest one may have been given to a file that is gone, and must not be used again
        StringBuilder out = new StringBuilder("{\"").append(VERSION).append("\":").append(version).append(more).append(",\"").append(FILES).append("\":{");
        String between = "";
        for (int level : levels.toArray()) {
            // All at once, as others may write meanwhile
            Column[] columns = {new Column(true), new Column(true), new Column(false), new Column(true)};
            files.visit(level, (x, z, pieces, number) -> {
                columns[0].add(x);
                columns[1].add(z);
                columns[2].add(pieces);
                columns[3].add(number);
            });
            if (!columns[0].text.isEmpty()) {
                out.append(between).append('"').append(level).append("\":[").append(Arrays.stream(columns).map(column -> "[" + column.text + "]").collect(Collectors.joining(",")))
                        .append(']');
                between = ",";
            }
        }
        return Pack.zip(out.append("}}").toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Numbers as text. Most only say how much more they are than the one before, as that is nearly always the same and takes little room. */
    private static final class Column {

        private final StringBuilder text = new StringBuilder();
        private final boolean isInSteps;
        private int before;

        private Column(boolean isInSteps) {
            this.isInSteps = isInSteps;
        }

        private void add(int number) {
            this.text.append(this.text.isEmpty() ? "" : ",").append(number - this.before);
            this.before = this.isInSteps ? number : 0;
        }
    }

    private void forgetList() {
        synchronized (this.listLock) {
            this.listChanges++;
            this.list = null;
            this.roughList = null;
            this.first.clear();
        }
    }

    /** Writes the list down. Until then the journal knows what is different. */
    public void save() throws IOException {
        Pack.write(looseFile(), out -> {
            Writer text = new OutputStreamWriter(out, StandardCharsets.UTF_8);
            text.write(PACKING);
            for (Key key : this.loose.all()) {
                text.write(key.level + "/" + key.x + "_" + key.z + "\n");
            }
            for (Key key : this.waiting == 0 ? List.<Key>of() : this.entries.waiting(Integer.MAX_VALUE)) {
                text.write(key.level + "/" + key.x + "_" + key.z + "\n");
            }
            text.flush();
        });
        Pack.write(listFile(), list());
        this.journal.clear();
    }
}
