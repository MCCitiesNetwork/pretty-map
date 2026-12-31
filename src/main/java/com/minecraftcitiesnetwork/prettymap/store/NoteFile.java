package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Short notes about places, all in one file, as each would take a block of the disk on its own. A new note is added at the end, and
 * counts for more than those before it about the same place. The file is written as a whole only once a third of it counts no
 * more. When the server is killed, or the power fails, all is as it was up to the first note that did not arrive as a whole. One thread
 * writes, and any may read.
 */
final class NoteFile {

    /** Of what a file takes on the disk. */
    static final int BLOCK = 4096;
    /** Before each note: x, z, its length, and the checksum of those and the note. */
    private static final int HEAD = 4 * Integer.BYTES;
    private static final int SUMMED = 3 * Integer.BYTES;

    private final Path file;
    /** What counts. An empty note stands for none, and is never in here. */
    private final Map<ChunkPlace, byte[]> notes = new ConcurrentHashMap<>();
    /** How long the file is, and how long it would be with only what counts. */
    private long size;
    private long needed;
    /** Whether something may stand at the end that is no note, so that nobody would find what comes after it. */
    private boolean isTorn;

    NoteFile(@NotNull Path file) throws IOException {
        this.file = file;
        if (Files.notExists(file)) {
            return;
        }
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(file));
        while (in.remaining() >= HEAD) {
            int start = in.position();
            ChunkPlace place = new ChunkPlace(in.getInt(), in.getInt());
            int length = in.getInt();
            int sum = in.getInt();
            if (length < 0 || length > in.remaining() || sum != sum(in.array(), start, length)) {
                break;
            }
            byte[] note = new byte[length];
            in.get(note);
            keep(place, note);
            this.size = in.position();
        }
        this.isTorn = this.size < in.limit();
    }

    /** Of a note that begins there, without the checksum itself. */
    private static int sum(byte @NotNull [] bytes, int start, int length) {
        CRC32 sum = new CRC32();
        sum.update(bytes, start, SUMMED);
        sum.update(bytes, start + HEAD, length);
        return (int) sum.getValue();
    }

    private void keep(@NotNull ChunkPlace place, byte @NotNull [] note) {
        byte[] before = note.length == 0 ? this.notes.remove(place) : this.notes.put(place, note);
        this.needed += (note.length == 0 ? 0 : HEAD + note.length) - (before == null ? 0 : HEAD + before.length);
    }

    /** Whether anything was ever written. */
    boolean isThere() {
        return Files.exists(this.file);
    }

    byte @Nullable [] note(@NotNull ChunkPlace place) {
        return this.notes.get(place);
    }

    @NotNull List<ChunkPlace> places() {
        return List.copyOf(this.notes.keySet());
    }

    void put(@NotNull ChunkPlace place, byte @NotNull [] note) throws IOException {
        put(Map.of(place, note));
    }

    void remove(@NotNull ChunkPlace place) throws IOException {
        if (this.notes.containsKey(place)) {
            put(place, new byte[0]);
        }
    }

    void put(@NotNull Map<ChunkPlace, byte[]> fresh) throws IOException {
        fresh.forEach(this::keep);
        byte[] added = bytes(fresh);
        if (this.isTorn || this.size + added.length > Math.max(this.needed + this.needed / 2, BLOCK)) {
            writeAll();
            return;
        }
        // Until all of it is there
        this.isTorn = true;
        Files.createDirectories(this.file.getParent());
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            ByteBuffer out = ByteBuffer.wrap(added);
            while (out.hasRemaining()) {
                channel.write(out);
            }
        }
        this.size += added.length;
        this.isTorn = false;
    }

    void clear() throws IOException {
        this.notes.clear();
        this.needed = 0;
        if (isThere()) {
            writeAll();
        }
    }

    /** Writes the file as short as it can be, unless it is. Returns whether it was not. */
    boolean shorten() throws IOException {
        if (this.size == this.needed && !this.isTorn) {
            return false;
        }
        writeAll();
        return true;
    }

    private void writeAll() throws IOException {
        // If this fails, the next time as well
        this.isTorn = true;
        Pack.write(this.file, bytes(this.notes));
        this.size = this.needed;
        this.isTorn = false;
    }

    private static byte @NotNull [] bytes(@NotNull Map<ChunkPlace, byte[]> notes) {
        ByteBuffer out = ByteBuffer.allocate(notes.values().stream().mapToInt(note -> HEAD + note.length).sum());
        notes.forEach((place, note) -> {
            int start = out.position();
            out.putInt(place.x()).putInt(place.z()).putInt(note.length).putInt(0).put(note);
            out.putInt(start + SUMMED, sum(out.array(), start, note.length));
        });
        return out.array();
    }
}
