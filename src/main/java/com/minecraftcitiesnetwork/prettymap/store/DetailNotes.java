package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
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

    /** All that can be read. A region without a note is read again. */
    public @NotNull Map<ChunkPlace, Note> read(@NotNull Logger logger) {
        Map<ChunkPlace, Note> all = new HashMap<>();
        for (ChunkPlace region : this.file.places()) {
            if (region.equals(SALT)) {
                continue;
            }
            try {
                all.put(region, note(this.file.note(region)));
            } catch (IOException | RuntimeException ex) {
                logger.log(Level.FINE, "Looks at all blocks of region " + region + " again", ex);
            }
        }
        return all;
    }

    private static @NotNull Note note(byte @NotNull [] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int area = in.readInt();
            int readAt = in.readInt();
            List<BlockDetail> details = new ArrayList<>();
            BitSet ahead = new BitSet();
            if (in.available() > 0) {
                try (DataInputStream list = new DataInputStream(new InflaterInputStream(in))) {
                    int count = list.readInt();
                    if (count < 0) {
                        details = columns(list, -count);
                    }
                    // As it was when there were only heads: one after another
                    for (int left = count; left > 0; left--) {
                        details.add(new BlockDetail(list.readInt(), list.readInt(), list.readInt(), list.readUTF()));
                    }
                    // Notes of older versions end here
                    ahead = BitSet.valueOf(list.readAllBytes());
                }
            }
            return new Note(area, readAt, List.copyOf(details), ahead);
        }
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

    private static @NotNull List<BlockDetail> columns(@NotNull DataInputStream in, int count) throws IOException {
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
        List<BlockDetail> all = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            all.add(new BlockDetail(columns.get(0)[k], columns.get(1)[k], columns.get(2)[k], in.readUTF()));
        }
        return all;
    }

    /** In one byte when it is between -64 and 63, and in more otherwise. */
    private static void writeSmall(@NotNull DataOutputStream out, int number) throws IOException {
        int left = number << 1 ^ number >> 31;
        for (; (left & ~SEVEN_BITS) != 0; left >>>= 7) {
            out.writeByte(left | SEVEN_BITS + 1);
        }
        out.writeByte(left);
    }

    private static int readSmall(@NotNull DataInputStream in) throws IOException {
        int all = 0;
        int shift = 0;
        int next;
        do {
            next = in.readByte();
            all |= (next & SEVEN_BITS) << shift;
            shift += 7;
        } while (next < 0);
        return all >>> 1 ^ -(all & 1);
    }
}
