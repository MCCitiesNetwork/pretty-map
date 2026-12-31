package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files that say where lamps shine at night. docs/map-format.md describes them. The number of a version is the checksum
 * of what is in the file, so the same light always has the same address.
 */
public final class LightFiles {

    /** So many cells lie along each side of a file. */
    public static final int WIDE = 256;
    private static final int CELLS = WIDE * WIDE;
    /** A cell of the next level stands for 4 x 4 of this one. */
    private static final int STEP = 4;
    private static final int LEVELS = 3;
    /** Up to version 0.1.5 each note was a file of its own in this folder. */
    private static final String OLD_NOTES = "saved";
    /** The number that files with what lies under cover have in place of a level. */
    private static final int COVERED = 3;
    /** So many chunks lie in such a file, with so many bricks on top of each other, and so many boxes in each. */
    public static final int CHUNKS = 1024;
    private static final int HIGH = 12;
    private static final int BOXES = 512;
    private static final int LIGHT_BITS = 4;
    private static final int LIGHT = 15;
    private static final int BYTE = 255;
    private static final Pattern OLD_NOTE = Pattern.compile("(-?\\d+)_(-?\\d+)\\.gz");
    /** Before the end of a packed file comes the checksum, and then the length. */
    private static final int END = 8;
    private static final long UNSIGNED = 0xffffffffL;

    private record Place(int level, int x, int z) {
    }

    private final Path folder;
    private final Map<Place, Integer> versions = new TreeMap<>(Comparator.comparingInt(Place::level).thenComparingInt(Place::x)
            .thenComparingInt(Place::z));

    private boolean isListOld;
    private final NoteFile notes;
    /** Files that are not as small as they get. */
    private final LooseFiles<Place> loose = new LooseFiles<>(new LooseFiles.Source<>() {

        @Override
        public @Nullable ByteBuffer open(@NotNull Place place) throws IOException {
            // Fewer bytes would take longer to unpack here, and there are only few of these
            if (place.level() == 1 || place.level() == 2) {
                return null;
            }
            // Many are this small. In fewer bytes they would take the same space, but longer to unpack
            byte[] packed = Files.size(file(place)) <= NoteFile.BLOCK ? null : bytes(file(place));
            return packed == null || Packer.isPacked(packed, Packer.SQUEEZED) ? null : ByteBuffer.wrap(Pack.unzip(packed));
        }

        @Override
        public long size(@NotNull Place place) throws IOException {
            return Files.size(file(place));
        }

        @Override
        public void write(@NotNull Place place, byte @NotNull [] content) throws IOException {
            Pack.write(file(place), content);
        }
    });

    /**
     * What cannot be read is worked out again.
     *
     * @param map the folder of the world's map
     */
    public LightFiles(@NotNull Path map) throws IOException {
        this.folder = map.resolve("light");
        this.notes = new NoteFile(this.folder.resolve("saved.log"));
        takeOldNotes();
        try {
            byte[] list = bytes(this.folder.resolve("list.gz"));
            if (list != null) {
                ByteBuffer in = ByteBuffer.wrap(Pack.unzip(list)).order(ByteOrder.LITTLE_ENDIAN);
                while (in.hasRemaining()) {
                    this.versions.put(new Place(in.getInt(), in.getInt(), in.getInt()), in.getInt());
                }
            }
        } catch (IOException | RuntimeException ex) {
            // Such as after a power cut. With the notes everything would count as done
            this.versions.clear();
            this.isListOld = true;
            forgetNotes();
        }
        this.versions.keySet().forEach(place -> this.loose.add(place, 0));
    }

    /** Puts the notes of older versions into the one file, and then takes them away. */
    private void takeOldNotes() throws IOException {
        Path older = this.folder.resolve(OLD_NOTES);
        List<Path> files;
        try (Stream<Path> all = Files.list(older)) {
            files = all.toList();
        } catch (NoSuchFileException ex) {
            return;
        }
        // Otherwise all of them are in it already, and it may know better
        if (!this.notes.isThere()) {
            Map<ChunkPlace, byte[]> notes = new HashMap<>();
            for (Path file : files) {
                Matcher name = OLD_NOTE.matcher(file.getFileName().toString());
                if (name.matches()) {
                    notes.put(new ChunkPlace(Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2))), Files.readAllBytes(file));
                }
            }
            this.notes.put(notes);
        }
        try {
            for (Path file : files) {
                Files.delete(file);
            }
            Files.delete(older);
        } catch (IOException ex) {
            // Nobody reads them any more, and the next start tries again
        }
    }

    /**
     * A file for a page, from any thread.
     *
     * @param name   what comes after {@code light/}
     * @param wanted the version that the page has heard of, or -1
     */
    public static @Nullable MapFile read(@NotNull Path map, @NotNull String name, long wanted) throws IOException {
        byte[] packed = bytes(map.resolve("light").resolve(name));
        if (packed == null) {
            // Until the first light is found, the list is empty
            return name.equals("list.gz") ? new MapFile(Pack.zip(new byte[0]), false) : null;
        }
        return new MapFile(packed, (versionOf(packed) & UNSIGNED) == wanted);
    }

    private static byte @Nullable [] bytes(@NotNull Path file) throws IOException {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    private static int versionOf(byte @NotNull [] packed) {
        return ByteBuffer.wrap(packed).order(ByteOrder.LITTLE_ENDIAN).getInt(packed.length - END);
    }

    private @NotNull Path file(@NotNull Place place) {
        return this.folder.resolve(place.level + "/" + place.x + "_" + place.z + ".gz");
    }

    /** Null where it is dark. */
    private byte @Nullable [] unzipped(@NotNull Place place) throws IOException {
        if (!this.versions.containsKey(place)) {
            return null;
        }
        try {
            return Pack.unzip(Files.readAllBytes(file(place)));
        } catch (EOFException | ZipException | NoSuchFileException ex) {
            // Or it would count as the one that is there, when what is found again is the same
            this.versions.merge(place, 1, Integer::sum);
            throw ex;
        }
    }

    /** The cells of a file of the finest level, row by row: four bits of light, and above them how high it lies. */
    public char @NotNull [] cells(int x, int z) throws IOException {
        return cells(new Place(0, x, z));
    }

    private char @NotNull [] cells(@NotNull Place place) throws IOException {
        char[] cells = new char[CELLS];
        byte[] in = unzipped(place);
        if (in != null) {
            int at = CELLS / 2;
            int height = 0;
            for (int i = 0; i < CELLS; i++) {
                int light = in[i >> 1] >> (i & 1) * LIGHT_BITS & LIGHT;
                if (light > 0) {
                    height = height + in[at++] & BYTE;
                    cells[i] = (char) (height << LIGHT_BITS | light);
                }
            }
        }
        return cells;
    }

    /** The boxes of each chunk in a region file, as {@code LampLight} finds them, or null for a chunk without any light under cover. */
    public byte @Nullable [] @NotNull [] boxes(int x, int z) throws IOException {
        byte[][] chunks = new byte[CHUNKS][];
        Place place = new Place(COVERED, x, z);
        byte[] in = unzipped(place);
        if (in == null) {
            return chunks;
        }
        int at = CHUNKS * HIGH / Byte.SIZE;
        for (int brick = 0; brick < CHUNKS * HIGH; brick++) {
            if ((in[brick / Byte.SIZE] >> brick % Byte.SIZE & 1) == 0) {
                continue;
            }
            int chunk = brick / HIGH;
            if (chunks[chunk] == null) {
                chunks[chunk] = new byte[HIGH * BOXES];
            }
            for (int i = 0; i < BOXES; i++) {
                chunks[chunk][brick % HIGH * BOXES + i] = (byte) (in[at + (i >> 1)] >> (i & 1) * LIGHT_BITS & LIGHT);
            }
            at += BOXES / 2;
        }
        return chunks;
    }

    public void putBoxes(int x, int z, byte @Nullable [] @NotNull [] chunks) throws IOException {
        byte[] there = new byte[CHUNKS * HIGH / Byte.SIZE];
        ByteArrayOutputStream bricks = new ByteArrayOutputStream();
        byte[] packed = new byte[BOXES / 2];
        for (int brick = 0; brick < CHUNKS * HIGH; brick++) {
            byte[] boxes = chunks[brick / HIGH];
            if (boxes == null) {
                continue;
            }
            Arrays.fill(packed, (byte) 0);
            boolean isDark = true;
            for (int i = 0; i < BOXES; i++) {
                int light = boxes[brick % HIGH * BOXES + i];
                packed[i >> 1] |= (byte) (light << (i & 1) * LIGHT_BITS);
                isDark &= light == 0;
            }
            if (!isDark) {
                there[brick / Byte.SIZE] |= (byte) (1 << brick % Byte.SIZE);
                bricks.writeBytes(packed);
            }
        }
        byte[] all = Arrays.copyOf(there, there.length + bricks.size());
        System.arraycopy(bricks.toByteArray(), 0, all, there.length, bricks.size());
        write(new Place(COVERED, x, z), bricks.size() == 0 ? null : Pack.zip(all));
    }

    private static byte @NotNull [] pack(char @NotNull [] cells) throws IOException {
        ByteBuffer out = ByteBuffer.allocate(CELLS / 2 + CELLS);
        out.position(CELLS / 2);
        int before = 0;
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] != 0) {
                out.put(i >> 1, (byte) (out.get(i >> 1) | (cells[i] & LIGHT) << (i & 1) * LIGHT_BITS));
                out.put((byte) ((cells[i] >> LIGHT_BITS) - before));
                before = cells[i] >> LIGHT_BITS;
            }
        }
        byte[] used = new byte[out.position()];
        out.get(0, used);
        return Pack.zip(used);
    }

    private record Changed(@NotNull Place place, byte @Nullable [] packed) {
    }

    /** Writes a file of the finest level, and what shows the same from farther away. Does nothing when it is no other one. */
    public void put(int x, int z, char @NotNull [] cells) throws IOException {
        Deque<Changed> changed = new ArrayDeque<>();
        Place place = new Place(0, x, z);
        char[] now = cells;
        while (true) {
            byte[] packed = isDark(now) ? null : pack(now);
            if (isThere(place, packed)) {
                break;
            }
            changed.push(new Changed(place, packed));
            if (place.level == LEVELS - 1) {
                break;
            }
            Place next = new Place(place.level + 1, Math.floorDiv(place.x, STEP), Math.floorDiv(place.z, STEP));
            char[] all = cellsAbove(next);
            shrink(now, all, cornerIn(place));
            place = next;
            now = all;
        }
        // From the roughest one down: when one cannot be written, the finest counts as another one the next time as well
        for (Changed each : changed) {
            write(each.place, each.packed);
        }
    }

    private static int cornerIn(@NotNull Place place) {
        return Math.floorMod(place.z, STEP) * WIDE / STEP * WIDE + Math.floorMod(place.x, STEP) * WIDE / STEP;
    }

    /** A damaged file is put together again from those below it. */
    private char @NotNull [] cellsAbove(@NotNull Place place) throws IOException {
        try {
            return cells(place);
        } catch (EOFException | ZipException | NoSuchFileException ex) {
            char[] all = new char[CELLS];
            for (int i = 0; i < STEP * STEP; i++) {
                Place below = new Place(place.level - 1, place.x * STEP + i % STEP, place.z * STEP + i / STEP);
                shrink(below.level == 0 ? cellsOrDark(below) : cellsAbove(below), all, cornerIn(below));
            }
            return all;
        }
    }

    private char @NotNull [] cellsOrDark(@NotNull Place place) throws IOException {
        try {
            return cells(place);
        } catch (EOFException | ZipException | NoSuchFileException ex) {
            return new char[CELLS];
        }
    }

    private static boolean isDark(char @NotNull [] cells) {
        for (char cell : cells) {
            if (cell != 0) {
                return false;
            }
        }
        return true;
    }

    /** Writes nothing for null, where it is dark. */
    private void write(@NotNull Place place, byte @Nullable [] packed) throws IOException {
        if (isThere(place, packed)) {
            return;
        }
        this.loose.remove(place);
        if (packed == null) {
            Files.deleteIfExists(file(place));
            this.versions.remove(place);
        } else {
            Pack.write(file(place), packed);
            this.versions.put(place, versionOf(packed));
            this.loose.add(place, System.currentTimeMillis());
        }
        this.isListOld = true;
    }

    private boolean isThere(@NotNull Place place, byte @Nullable [] packed) {
        Integer before = this.versions.get(place);
        return packed == null ? before == null : before != null && before == versionOf(packed) && Files.exists(file(place));
    }

    /** Of 16 cells the bright ones count for more, as they do for the eye, and the brightest says how high all of it lies. */
    private static void shrink(char @NotNull [] from, char @NotNull [] to, int corner) {
        for (int i = 0; i < CELLS / STEP / STEP; i++) {
            int column = i % (WIDE / STEP);
            int row = i / (WIDE / STEP);
            int squares = 0;
            char brightest = 0;
            for (int k = 0; k < STEP * STEP; k++) {
                char cell = from[(row * STEP + k / STEP) * WIDE + column * STEP + k % STEP];
                int light = cell & LIGHT;
                squares += light * light;
                brightest = light > (brightest & LIGHT) ? cell : brightest;
            }
            int light = (int) Math.ceil(Math.sqrt(squares / (double) (STEP * STEP)));
            to[corner + row * WIDE + column] = (char) (brightest & ~LIGHT | light);
        }
    }

    /** Has to follow after files were written: pages know of them only by this list. Does nothing when it is the same. */
    public void saveList() throws IOException {
        if (!this.isListOld) {
            return;
        }
        ByteBuffer out = ByteBuffer.allocate(this.versions.size() * 4 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        this.versions.forEach((place, version) -> out.putInt(place.level).putInt(place.x).putInt(place.z).putInt(version));
        Pack.write(this.folder.resolve("list.gz"), Pack.zip(out.array()));
        this.isListOld = false;
    }

    /** Goes on for some milliseconds to pack files as small as they get. Returns whether there was one. What they show and their versions stay. */
    public boolean tidy(long now) throws IOException {
        return this.loose.goOn(now);
    }

    /** What was noted about a place of the finest level, or null. No page gets to see it. */
    public int @Nullable [] note(int x, int z) throws IOException {
        byte[] packed = this.notes.note(new ChunkPlace(x, z));
        if (packed == null) {
            return null;
        }
        ByteBuffer in = ByteBuffer.wrap(Pack.unzip(packed));
        int[] note = new int[in.remaining() / Integer.BYTES];
        in.asIntBuffer().get(note);
        return note;
    }

    public void saveNotes(@NotNull Map<ChunkPlace, int[]> notes) throws IOException {
        Map<ChunkPlace, byte[]> packed = new HashMap<>();
        for (Map.Entry<ChunkPlace, int[]> note : notes.entrySet()) {
            ByteBuffer out = ByteBuffer.allocate(note.getValue().length * Integer.BYTES);
            out.asIntBuffer().put(note.getValue());
            packed.put(note.getKey(), Pack.zip(out.array()));
        }
        this.notes.put(packed);
    }

    /** The places of the finest level of which anything is known, as x and z. */
    public @NotNull List<int[]> places() {
        List<int[]> places = new ArrayList<>();
        this.versions.keySet().stream().filter(place -> place.level == 0 || place.level == COVERED)
                .forEach(place -> places.add(new int[] {place.x, place.z}));
        this.notes.places().forEach(place -> places.add(new int[] {place.x(), place.z()}));
        return places;
    }

    /** Takes away all that is known of a place of the finest level. */
    public void remove(int x, int z) throws IOException {
        // First, or it would count as done if it came back to the map after a kill
        this.notes.remove(new ChunkPlace(x, z));
        put(x, z, new char[CELLS]);
        write(new Place(COVERED, x, z), null);
    }

    /** After this nothing counts as done. The files stay until there are others. */
    public void forgetNotes() throws IOException {
        this.notes.clear();
    }
}
