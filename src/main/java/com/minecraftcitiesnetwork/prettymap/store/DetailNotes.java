package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Which blocks of a world have a look of their own, or what hangs and stands there without being one, and up to when its region files were read for that. Only the thread of the map uses it. */
public final class DetailNotes {

    /**
     * What is known of a region.
     *
     * @param area    another number for each other part of it that is on the map, and for each other kind of thing that was looked for
     * @param readAt  when the last of its chunks was saved that was read, in seconds
     * @param ahead   the chunks, row by row, that are noted as the server told of them, without having read since then that it saved them
     */
    public record Note(int area, int readAt, @NotNull List<BlockDetail> details, @NotNull BitSet ahead) {

        public Note(int area, int readAt, @NotNull List<BlockDetail> details) {
            this(area, readAt, details, new BitSet());
        }
    }

    private static final int SEVEN_BITS = 127;
    private static final Comparator<BlockDetail> ORDER = Comparator.comparing(BlockDetail::kind).thenComparingInt(detail -> detail.z() >> 4)
            .thenComparingInt(detail -> detail.x() >> 4).thenComparingInt(BlockDetail::y).thenComparingInt(BlockDetail::z).thenComparingInt(BlockDetail::x);
    private static final List<ToIntFunction<BlockDetail>> COLUMNS = List.of(BlockDetail::x, BlockDetail::y, BlockDetail::z);

    /** No region lies there. */
    private static final ChunkPlace SALT = new ChunkPlace(Integer.MIN_VALUE, Integer.MIN_VALUE);
    private static final int SALT_BYTES = 16;

    private final NoteFile file;
    private final byte[] salt;

    /** Those about blocks. @param map the folder in which the map of the world lies */
    public static @NotNull DetailNotes ofBlocks(@NotNull Path map) throws IOException {
        Path file = map.resolve("details.log");
        // What it was called when it knew of nothing but heads
        Path before = map.resolve("heads.log");
        if (Files.exists(before) && Files.notExists(file)) {
            Files.move(before, file);
        }
        return new DetailNotes(file);
    }

    /** Those about what is no block, such as paintings. */
    public static @NotNull DetailNotes ofEntities(@NotNull Path map) throws IOException {
        return new DetailNotes(map.resolve("entities.log"));
    }

    private DetailNotes(@NotNull Path file) throws IOException {
        this.file = new NoteFile(file);
        byte[] salt = this.file.note(SALT);
        if (salt == null) {
            salt = new byte[SALT_BYTES];
            new SecureRandom().nextBytes(salt);
        }
        this.salt = salt;
    }

    /** By chance, and the same as long as there are signs or texts in the notes. Without it nobody can tell what the numbers of their texts stand for. */
    public byte @NotNull [] salt() {
        return this.salt.clone();
    }

    /** Those with a note. */
    public @NotNull List<ChunkPlace> regions() {
        return this.file.places().stream().filter(region -> !region.equals(SALT)).toList();
    }

    /** All that can be read. A region without a note is read again. */
    public @NotNull Map<ChunkPlace, Note> read(@NotNull Logger logger) {
        Map<ChunkPlace, Note> all = new HashMap<>();
        for (ChunkPlace region : regions()) {
            Note note = read(region, logger);
            if (note != null) {
                all.put(region, note);
            }
        }
        return all;
    }

    /** Null when there is none, or it cannot be read. */
    public @Nullable Note read(@NotNull ChunkPlace region, @NotNull Logger logger) {
        byte[] bytes = this.file.note(region);
        try {
            return bytes == null ? null : note(bytes);
        } catch (IOException | RuntimeException ex) {
            logger.log(Level.FINE, "Looks at all blocks of region " + region + " again", ex);
            return null;
        }
    }

    private static @NotNull Note note(byte @NotNull [] bytes) throws IOException {
        ByteBuffer head = ByteBuffer.wrap(bytes);
        int area = head.getInt();
        int readAt = head.getInt();
        if (!head.hasRemaining()) {
            return new Note(area, readAt, List.of());
        }
        ByteBuffer in;
        try (InputStream packed = new InflaterInputStream(new ByteArrayInputStream(bytes, head.position(), head.remaining()))) {
            in = ByteBuffer.wrap(packed.readAllBytes());
        }
        int count = in.getInt();
        // Above 0 as it was when there were only heads: one after another
        List<int[]> columns = count < 0 ? columns(in, -count) : null;
        List<BlockDetail> details = new ArrayList<>(Math.abs(count));
        Map<ByteBuffer, String> looks = new HashMap<>();
        for (int i = 0; i < Math.abs(count); i++) {
            details.add(columns == null ? new BlockDetail(in.getInt(), in.getInt(), in.getInt(), look(in, looks))
                    : new BlockDetail(columns.get(0)[i], columns.get(1)[i], columns.get(2)[i], look(in, looks)));
        }
        // Notes of older versions end here
        return new Note(area, readAt, List.copyOf(details), BitSet.valueOf(in));
    }

    /** Most look like others in the same region, and making each text anew would take most of the time. @param known those that came before, as they are written */
    private static @NotNull String look(@NotNull ByteBuffer in, @NotNull Map<ByteBuffer, String> known) throws IOException {
        int from = in.position();
        ByteBuffer written = in.slice(from, Short.BYTES + Short.toUnsignedInt(in.getShort(from)));
        in.position(from + written.remaining());
        String look = known.get(written);
        if (look == null) {
            look = new DataInputStream(new ByteArrayInputStream(in.array(), from, written.remaining())).readUTF();
            known.put(written, look);
        }
        return look;
    }

    public void remove(@NotNull Collection<ChunkPlace> regions) throws IOException {
        if (!regions.isEmpty()) {
            this.file.put(regions.stream().collect(Collectors.toMap(Function.identity(), region -> new byte[0])));
        }
    }

    /** Leaves nothing of it on the disk. */
    public void clear() throws IOException {
        this.file.clear();
    }

    public void write(@NotNull Map<ChunkPlace, Note> fresh) throws IOException {
        Map<ChunkPlace, byte[]> notes = new HashMap<>();
        for (Map.Entry<ChunkPlace, Note> one : fresh.entrySet()) {
            notes.put(one.getKey(), bytes(one.getValue()));
        }
        if (this.file.note(SALT) == null && fresh.values().stream().anyMatch(note -> note.details.stream().anyMatch(detail -> detail.kind() == BlockDetail.Kind.SIGN || detail.kind() == BlockDetail.Kind.TEXT))) {
            this.file.put(SALT, this.salt);
        }
        this.file.put(notes);
    }

    private static byte @NotNull [] bytes(@NotNull Note note) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(note.area);
            out.writeInt(note.readAt);
        }
        // Most regions have none, and then these few bytes are all there is
        if (!note.details.isEmpty() || !note.ahead.isEmpty()) {
            try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
                    DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
                // Those next to each other look alike and stand on the same height, so all of this packs to three quarters
                List<BlockDetail> all = note.details.stream().sorted(ORDER).toList();
                out.writeInt(-all.size());
                for (ToIntFunction<BlockDetail> column : COLUMNS) {
                    int before = 0;
                    for (BlockDetail detail : all) {
                        writeSmall(out, column.applyAsInt(detail) - before);
                        before = column.applyAsInt(detail);
                    }
                }
                for (BlockDetail detail : all) {
                    out.writeUTF(detail.look());
                }
                out.write(note.ahead.toByteArray());
            }
        }
        return bytes.toByteArray();
    }

    private static @NotNull List<int[]> columns(@NotNull ByteBuffer in, int count) {
        List<int[]> columns = new ArrayList<>();
        for (int i = 0; i < COLUMNS.size(); i++) {
            int[] column = new int[count];
            int before = 0;
            for (int k = 0; k < count; k++) {
                before += readSmall(in);
                column[k] = before;
            }
            columns.add(column);
        }
        return columns;
    }

    /** In one byte when it is between -64 and 63, and in more otherwise. */
    private static void writeSmall(@NotNull DataOutputStream out, int number) throws IOException {
        int left = number << 1 ^ number >> 31;
        for (; (left & ~SEVEN_BITS) != 0; left >>>= 7) {
            out.writeByte(left | SEVEN_BITS + 1);
        }
        out.writeByte(left);
    }

    private static int readSmall(@NotNull ByteBuffer in) {
        int all = 0;
        int shift = 0;
        int next;
        do {
            next = in.get();
            all |= (next & SEVEN_BITS) << shift;
            shift += 7;
        } while (next < 0);
        return all >>> 1 ^ -(all & 1);
    }
}
