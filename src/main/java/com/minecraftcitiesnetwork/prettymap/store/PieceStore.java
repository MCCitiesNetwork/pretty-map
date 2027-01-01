package com.minecraftcitiesnetwork.prettymap.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files the page loads. Each holds four neighbouring pieces, as the page always needs those together. Those of props are so small
 * that all of them lie in one file on the disk. One thread writes, and any may read.
 */
public final class PieceStore {

    private static final int NUMBERS = 4;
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
    /** {@link Squeezer} makes one in a hundred files smaller than this share of those of Java. */
    private static final double SMALLEST = 0.8;
    /** The level of props. A file there has some hundred bytes, and each would take a whole block. */
    private static final int TOGETHER = 7;
    /** The file of props is written as a whole again after so many milliseconds at the earliest. */
    private static final long SHORTEN_EVERY = 600_000;
    private static final Pattern LOOSE_PROPS = Pattern.compile("(-?\\d+)_(-?\\d+)\\.gz");
    private static final Pattern LOOSE = Pattern.compile("(\\d+)/(-?\\d+)_(-?\\d+)");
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

    /**
     * @param pieces    which of the four there are, one bit each
     * @param isWritten false while the file is being replaced, when nobody knows which version is on disk
     * @param isKnown   whether somebody may have this version already
     */
    private record Entry(int pieces, int version, boolean isWritten, boolean isKnown) {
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
    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();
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
    /** Files that were noted before the server was killed. Nobody knows whether they came to the disk. */
    private final Set<Key> unsure = new HashSet<>();
    private final Object listLock = new Object();
    /** Counts changes of the list. Guarded by the lock, as is the list. */
    private int listChanges;
    /** The list as it is now, once somebody has asked for it. */
    private byte[] list;
    /** What {@link #firstOf} has found since the last change. */
    private final Map<First, List<State>> first = new HashMap<>();

    private record First(int level, int most) {
    }

    public PieceStore(@NotNull Path folder) throws IOException {
        this.folder = folder;
        this.journal = new Journal(folder.resolve("list.log"), 5);
        this.together = new NoteFile(folder.resolve("props.log"));
        if (Files.exists(listFile())) {
            read(new String(Pack.unzip(Files.readAllBytes(listFile())), StandardCharsets.UTF_8));
        }
        String loose = Files.exists(looseFile()) ? Files.readString(looseFile()) : "";
        if (loose.startsWith(PACKING)) {
            Matcher keys = LOOSE.matcher(loose);
            while (keys.find()) {
                this.loose.add(new Key(Integer.parseInt(keys.group(1)), Integer.parseInt(keys.group(2)),
                        Integer.parseInt(keys.group(3))), 0L);
            }
        } else {
            this.entries.keySet().forEach(key -> this.loose.add(key, 0));
        }
        List<int[]> notes = this.journal.read();
        boolean wasKilled = !notes.isEmpty();
        // Versions begin at 1. A power cut can leave zeros, which would say that the file in the middle of the map is gone
        notes.removeIf(note -> note[4] <= 0);
        for (int[] note : notes) {
            Key key = new Key(note[0], note[1], note[2]);
            this.version = Math.max(this.version, note[4]);
            this.loose.add(key, 0);
            this.unsure.add(key);
            if (note[3] == 0) {
                this.entries.remove(key);
            } else {
                this.entries.put(key, new Entry(note[3], note[4], true, true));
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
            if (!this.entries.containsKey(new Key(TOGETHER, place.x(), place.z()))) {
                this.together.remove(place);
            }
        }
    }

    /** Throws all files away. */
    public void clear() throws IOException {
        Files.deleteIfExists(listFile());
        for (Key key : this.entries.keySet()) {
            if (key.level != TOGETHER) {
                Files.deleteIfExists(file(key));
            }
        }
        this.together.clear();
        this.entries.clear();
        this.loose.clear();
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
        this.loose.remove(key);
        delete(key);
    }

    /** Before version 0.1.6 each file of props lay on its own. After a kill in between, those that are in the one file already count. */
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
        return this.entries.keySet().stream().filter(key -> key.level == TOGETHER && this.together.note(new ChunkPlace(key.x, key.z)) == null).toList();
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

    private void read(@NotNull String text) {
        JsonObject list = JsonParser.parseString(text).getAsJsonObject();
        if (list.has(VERSION)) {
            this.version = list.get(VERSION).getAsInt();
        }
        if (!list.has(FILES)) {
            readRows(list);
            return;
        }
        for (Map.Entry<String, JsonElement> level : list.getAsJsonObject(FILES).entrySet()) {
            int[][] columns = level.getValue().getAsJsonArray().asList().stream().map(PieceStore::numbers)
                    .toArray(int[][]::new);
            int x = 0;
            int z = 0;
            int version = 0;
            for (int i = 0; i < columns[0].length; i++) {
                x += columns[0][i];
                z += columns[1][i];
                version += columns[3][i];
                this.entries.put(new Key(Integer.parseInt(level.getKey()), x, z), new Entry(columns[2][i], version, true, true));
            }
        }
    }

    /**
     * The list as it was written before it had columns: all numbers of a file, and then those of the next. The oldest
     * ones do not say which version was the highest.
     */
    private void readRows(@NotNull JsonObject list) {
        for (Map.Entry<String, JsonElement> level : list.entrySet()) {
            if (level.getKey().equals(VERSION)) {
                continue;
            }
            int[] numbers = numbers(level.getValue());
            for (int i = 0; i + NUMBERS <= numbers.length; i += NUMBERS) {
                this.entries.put(new Key(Integer.parseInt(level.getKey()), numbers[i], numbers[i + 1]),
                        new Entry(numbers[i + 2], numbers[i + 3], true, true));
                this.version = Math.max(this.version, numbers[i + 3]);
            }
        }
    }

    private static int @NotNull [] numbers(@NotNull JsonElement list) {
        return list.getAsJsonArray().asList().stream().mapToInt(JsonElement::getAsInt).toArray();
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
        Entry entry = this.entries.get(key);
        if (entry == null) {
            return false;
        }
        // Without reading what goes as a whole, which may be broken
        boolean isRead = (entry.pieces & ~pieces) != 0 && load(key);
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
        Entry was = this.entries.get(key);
        if (pieces == 0) {
            if (was == null) {
                return false;
            }
            this.journal.add(key.level, key.x, key.z, 0, ++this.version);
            this.entries.remove(key);
            this.settled = this.version;
            forgetList();
            this.loose.remove(key);
            delete(key);
            return true;
        }
        ByteBuffer content = join(parts, this.fresh);
        this.fresh = content;
        if (was != null && isThere && was.isWritten && this.old.equals(content)) {
            return false;
        }
        Entry now = new Entry(pieces, this.version + 1, true, false);
        byte[] zipped = packed == null ? tools().packer.zip(content, true) : packed;
        if (was != null && isThere) {
            // New land is mostly written several times before anybody looks at it
            if (was.isKnown || this.steps.leadTo(key, was.version)) {
                this.steps.add(key, was.version, now.version, this.old, content);
            }
            this.entries.put(key, new Entry(was.pieces, was.version, false, true));
        }
        // Noted first: a version that was given out once must never stand for other content
        this.journal.add(key.level, key.x, key.z, pieces, now.version);
        this.version = now.version;
        this.loose.add(key, System.currentTimeMillis());
        write(key, zipped);
        this.entries.put(key, now);
        this.settled = now.version;
        forgetList();
        return true;
    }

    /**
     * Goes on for some milliseconds to pack files as small as they get, those that are not and did not change for a while. Their pieces are
     * then written in the dense way. They show the same, so their versions stay. Then the file of props forgets what counts no more.
     *
     * @return whether there was one, so that there may be more
     */
    public boolean tidy(long now) throws IOException {
        if (this.loose.goOn(now)) {
            return true;
        }
        if (now - this.shortened < SHORTEN_EVERY) {
            return false;
        }
        this.shortened = now;
        return this.together.shorten();
    }

    /** What is to be in a file, or null when it need not be packed again. */
    private @Nullable ByteBuffer openLoose(@NotNull Key key) throws IOException {
        byte[] zipped = this.entries.containsKey(key) ? content(key) : null;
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
            // Hardly any gzip can be as small, and looking for it takes ten times as long as all of this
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
        byte[] file = this.entries.containsKey(key) ? content(key) : null;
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

    /** All files of a level as they are now. Any thread may ask. */
    public @NotNull List<State> filesOf(int level) {
        return this.entries.keySet().stream().filter(key -> key.level == level)
                .sorted(Comparator.comparingInt(Key::x).thenComparingInt(Key::z)).map(this::stateOf).toList();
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
        Entry entry = this.entries.get(key);
        return entry == null ? new State(key, 0, 0) : new State(key, entry.pieces, entry.version);
    }

    /**
     * A file for a page, or null when there is none.
     *
     * @param wanted the version it asks for, or -1
     * @param has    the version it has already, or -1. The answer may then be only what is different
     */
    public @Nullable MapFile read(@NotNull Key key, long wanted, long has) throws IOException {
        // Noted first, or the next version may come without the step that leads there
        Entry before = this.entries.computeIfPresent(key, (name, entry) -> entry.isKnown ? entry : new Entry(entry.pieces, entry.version, entry.isWritten, true));
        byte[] steps = has < 0 ? null : this.steps.between(key, has, wanted);
        if (steps != null) {
            return new MapFile(steps, true);
        }
        byte[] content = content(key);
        return content == null ? null : new MapFile(content, before != null && before.isWritten && before.version == wanted
                && before == this.entries.get(key));
    }

    /** The list of all files, packed, which the page loads first. */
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
        Map<Integer, List<Map.Entry<Key, Entry>>> levels = new TreeMap<>();
        for (Map.Entry<Key, Entry> entry : this.entries.entrySet()) {
            levels.computeIfAbsent(entry.getKey().level, level -> new ArrayList<>()).add(entry);
        }
        // Not only for pages: the highest one may have been given to a file that is gone, and must not be used again
        StringBuilder out = new StringBuilder(this.entries.size() * 8 + 64).append("{\"").append(VERSION).append("\":")
                .append(version).append(",\"").append(FILES).append("\":{");
        String between = "";
        for (Map.Entry<Integer, List<Map.Entry<Key, Entry>>> level : levels.entrySet()) {
            List<Map.Entry<Key, Entry>> files = level.getValue();
            files.sort(Comparator.comparingInt((Map.Entry<Key, Entry> file) -> file.getKey().x)
                    .thenComparingInt(file -> file.getKey().z));
            out.append(between).append('"').append(level.getKey()).append("\":[");
            appendSteps(out, files, file -> file.getKey().x);
            out.append(',');
            appendSteps(out, files, file -> file.getKey().z);
            out.append(',').append(files.stream().map(file -> String.valueOf(file.getValue().pieces))
                    .collect(Collectors.joining(",", "[", "]"))).append(',');
            appendSteps(out, files, file -> file.getValue().version);
            out.append(']');
            between = ",";
        }
        byte[] now = Pack.zip(out.append("}}").toString().getBytes(StandardCharsets.UTF_8));
        synchronized (this.listLock) {
            if (from == this.listChanges) {
                this.list = now;
            }
        }
        return now;
    }

    /** Each number as how much it is more than the one before, as those are nearly all the same and take little room. */
    private static void appendSteps(@NotNull StringBuilder out, @NotNull List<Map.Entry<Key, Entry>> files,
                                    @NotNull ToIntFunction<Map.Entry<Key, Entry>> number) {
        int before = 0;
        String between = "[";
        for (Map.Entry<Key, Entry> file : files) {
            int now = number.applyAsInt(file);
            out.append(between).append(now - before);
            before = now;
            between = ",";
        }
        out.append(']');
    }

    private void forgetList() {
        synchronized (this.listLock) {
            this.listChanges++;
            this.list = null;
            this.first.clear();
        }
    }

    /** Writes the list down. Until then the journal knows what is different. */
    public void save() throws IOException {
        Pack.write(looseFile(), (PACKING + this.loose.all().stream().map(key -> key.level + "/" + key.x + "_" + key.z + "\n")
                .collect(Collectors.joining())).getBytes(StandardCharsets.UTF_8));
        Pack.write(listFile(), list());
        this.journal.clear();
    }
}
