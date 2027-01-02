package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.DataFormatException;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import net.jpountz.lz4.LZ4BlockInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The saved chunks of a world, read straight from its region files. The server may write to them at the same time, so
 * a chunk counts only when its entry in the file's index was the same before and after reading it. For one thread at a
 * time: a world has many thousand chunks, so the room for reading them is used again and again, and the last file stays
 * open for the next chunk. Close it whenever there is nothing more to read for now. It can still be used afterwards.
 */
public final class RegionFolder implements DetailSource {

    public static final int CHUNKS = 1024;
    private static final int SECTOR = 4096;
    private static final int TRIES = 4;
    private static final int OUTSIDE = 128;
    /** Before each chunk come its length and how it is packed. */
    private static final int HEAD = 5;
    /** Room for most chunks. A few need up to 64 MB, and what is larger than this is not kept for the next ones. */
    private static final int PACKED = 1 << 16;
    private static final int UNPACKED = 1 << 19;
    private static final int MOST_KEPT = 1 << 22;

    private final Path folder;
    // Large, so they are here only from the first chunk until relax
    private @Nullable ChunkNbt reader;
    private byte[] packed;
    private byte[] unpacked;
    private final ByteBuffer entry = ByteBuffer.allocateDirect(4);
    private Inflater inflater;
    private Path openPath;
    private FileChannel open;

    public RegionFolder(@NotNull Path folder) {
        this.folder = folder;
    }

    @Override
    public @NotNull Path file(int regionX, int regionZ) {
        return this.folder.resolve("r." + regionX + "." + regionZ + ".mca");
    }

    @Override
    public int @Nullable [] savedAt(int regionX, int regionZ) throws IOException {
        return savedAt(regionX, regionZ, false);
    }

    /** @param isEmptyToo whether chunks count that were saved and have nothing in them any more, as those of entities */
    int @Nullable [] savedAt(int regionX, int regionZ, boolean isEmptyToo) throws IOException {
        try (FileChannel file = FileChannel.open(file(regionX, regionZ), StandardOpenOption.READ)) {
            ByteBuffer index = read(file, 0, SECTOR * 2);
            if (index == null) {
                return null;
            }
            int[] times = new int[CHUNKS];
            for (int i = 0; i < CHUNKS; i++) {
                boolean isThere = index.getInt(i * 4) != 0;
                int time = index.getInt(SECTOR + i * 4);
                if (isThere) {
                    // Some tools write chunks without a time. 0 would mean that there is no chunk
                    times[i] = time == 0 ? 1 : time;
                } else if (isEmptyToo) {
                    times[i] = time;
                }
            }
            return times;
        } catch (NoSuchFileException ex) {
            return null;
        }
    }

    /**
     * Reads a file from its start to its end and keeps nothing of it, so that the system has it in memory when its chunks are asked for. A disk takes many times as long for a
     * thousand small pieces. Returns how many bytes there are, 0 without such a file.
     */
    public long readWhole(int regionX, int regionZ) throws IOException {
        if (this.packed == null) {
            this.packed = new byte[PACKED];
        }
        ByteBuffer part = ByteBuffer.wrap(this.packed);
        long all = 0;
        try (FileChannel file = FileChannel.open(file(regionX, regionZ), StandardOpenOption.READ)) {
            for (int more = file.read(part); more >= 0; more = file.read(part.clear())) {
                all += more;
            }
        } catch (NoSuchFileException ex) {
            return 0;
        }
        return all;
    }

    /** The blocks of a chunk, or null when it has not been saved yet. */
    public @Nullable List<ChunkSection> chunk(int chunkX, int chunkZ) throws IOException {
        return read(chunkX, chunkZ, nbt -> reader().sections(nbt));
    }

    /**
     * The blocks of a chunk, and what it knows of them besides their kinds.
     *
     * @param details null when nothing was sought, or it cannot be read
     * @param light   what was found in their light, or null when nobody asked for it
     */
    public record Detailed<L>(@NotNull List<ChunkSection> sections, @Nullable List<BlockDetail> details, @Nullable L light) {
    }

    /** {@link #chunk}, {@link #details} and {@link #litChunk} in one go, as unpacking a chunk takes most of the time. */
    public <L> @Nullable Detailed<L> detailedChunk(int chunkX, int chunkZ, @NotNull Set<BlockDetail.Kind> sought, @Nullable Function<List<LitSection>, L> light) throws IOException {
        return read(chunkX, chunkZ, nbt -> {
            List<LitSection> lit = light == null ? null : reader().litSections(nbt.duplicate());
            List<ChunkSection> sections = lit == null ? reader().sections(nbt.duplicate()) : lit.stream().map(LitSection::blocks).toList();
            List<BlockDetail> details = null;
            try {
                details = sought.isEmpty() ? null : reader().details(nbt, new ChunkPlace(chunkX, chunkZ), sought);
            } catch (RuntimeException ex) {
                // The map does well without them. Whoever looks for them alone will say what is wrong
            }
            L found = null;
            try {
                found = lit == null ? null : light.apply(lit);
            } catch (RuntimeException ex) {
                // The same
            }
            return new Detailed<>(sections, details, found);
        });
    }

    /** What somebody finds in the blocks of a chunk and the light of lamps, or null when it has not been saved yet. */
    public <L> @Nullable L litChunk(int chunkX, int chunkZ, @NotNull Function<List<LitSection>, L> light) throws IOException {
        return read(chunkX, chunkZ, nbt -> light.apply(reader().litSections(nbt)));
    }

    /** What a chunk knows of its blocks besides their kinds, or null when it has not been saved yet. @param sought only blocks of these kinds */
    @Override
    public @Nullable List<BlockDetail> details(int chunkX, int chunkZ, @NotNull Set<BlockDetail.Kind> sought) throws IOException {
        return read(chunkX, chunkZ, nbt -> reader().details(nbt, new ChunkPlace(chunkX, chunkZ), sought));
    }

    /** The entities of a chunk in a folder of those, or null when there are none. */
    @Nullable List<SavedEntity> entities(int chunkX, int chunkZ) throws IOException {
        return read(chunkX, chunkZ, nbt -> reader().entities(nbt));
    }

    private @NotNull ChunkNbt reader() {
        if (this.reader == null) {
            this.reader = new ChunkNbt();
        }
        return this.reader;
    }

    /**
     * Gives the unpacked data of a chunk to a reader and returns what that makes of it, or null when there is no such
     * chunk. The reader may be asked twice, and must not keep the data.
     */
    <T> @Nullable T read(int chunkX, int chunkZ, @NotNull Function<ByteBuffer, T> reader) throws IOException {
        Path path = file(chunkX >> 5, chunkZ >> 5);
        // A thread that is interrupted while it reads shuts the file
        if (this.open == null || !this.open.isOpen() || !path.equals(this.openPath)) {
            close();
            try {
                this.open = FileChannel.open(path, StandardOpenOption.READ);
                this.openPath = path;
            } catch (NoSuchFileException ex) {
                return null;
            }
        }
        return read(this.open, chunkX, chunkZ, reader);
    }

    /** Lets go of the file that was read last, and of memory outside of Java's. */
    @Override
    public void close() throws IOException {
        if (this.inflater != null) {
            this.inflater.end();
            this.inflater = null;
        }
        if (this.packed != null && this.packed.length > MOST_KEPT) {
            this.packed = null;
        }
        if (this.unpacked != null && this.unpacked.length > MOST_KEPT) {
            this.unpacked = null;
        }
        FileChannel last = this.open;
        this.open = null;
        if (last != null) {
            last.close();
        }
    }

    /** Gives back the room for reading chunks. The next one brings it again. */
    @Override
    public void relax() {
        this.reader = null;
        this.packed = null;
        this.unpacked = null;
    }

    private <T> @Nullable T read(@NotNull FileChannel file, int chunkX, int chunkZ,
                                 @NotNull Function<ByteBuffer, T> reader) throws IOException {
        long place = ((chunkX & 31) + (chunkZ & 31) * 32) * 4L;
        IOException last = null;
        for (int i = 0; i < TRIES; i++) {
            int entry = entry(file, place);
            if (entry == 0) {
                return null;
            }
            try {
                ByteBuffer nbt = content(file, (entry >>> 8) * (long) SECTOR, (entry & 255) * SECTOR, chunkX, chunkZ);
                if (entry(file, place) == entry) {
                    return nbt == null ? null : reader.apply(nbt);
                }
            } catch (IOException | RuntimeException ex) {
                // Most likely caught in the middle of being saved: look again.
                last = new IOException("Could not read chunk " + chunkX + ", " + chunkZ, ex);
            }
            pause();
        }
        throw last != null ? last : new IOException("Chunk " + chunkX + ", " + chunkZ + " keeps changing");
    }

    /** Where the file says that a chunk is. 0: nowhere. */
    private int entry(@NotNull FileChannel file, long place) throws IOException {
        this.entry.clear();
        return read(file, place, this.entry) == null ? 0 : this.entry.getInt(0);
    }

    /** @param room how many bytes the file sets aside for the chunk */
    private @Nullable ByteBuffer content(@NotNull FileChannel file, long from, int room, int chunkX, int chunkZ)
            throws IOException {
        if (this.packed == null || room > this.packed.length) {
            this.packed = new byte[Math.max(PACKED, room * 2)];
        }
        this.unpacked = this.unpacked == null ? new byte[UNPACKED] : this.unpacked;
        // All in one go. The last chunk of a file may end before its room does
        ByteBuffer all = ByteBuffer.wrap(this.packed, 0, room);
        read(file, from, all);
        int there = all.position();
        if (there < HEAD) {
            throw new IOException("The file ends too early");
        }
        int length = all.getInt(0) - 1;
        int packing = all.get(4) & 0xff;
        if (length < 0) {
            return null;
        }
        ByteBuffer body;
        if ((packing & OUTSIDE) != 0) {
            body = ByteBuffer.wrap(Files.readAllBytes(this.folder.resolve("c." + chunkX + "." + chunkZ + ".mcc")));
        } else {
            if (length > there - HEAD) {
                throw new IOException("The chunk is longer than its place in the file");
            }
            body = length == 0 ? null : ByteBuffer.wrap(this.packed, HEAD, length);
        }
        if (body == null) {
            return null;
        }
        return switch (packing & ~OUTSIDE) {
            case 1 -> unpack(new GZIPInputStream(streamOf(body), SECTOR * 4));
            case 2 -> inflate(body);
            case 3 -> body;
            case 4 -> unpack(LZ4BlockInputStream.newBuilder().build(streamOf(body)));
            default -> throw new IOException("Chunks with compression type " + packing + " cannot be read. Set"
                    + " region-file-compression in server.properties to deflate");
        };
    }

    private static @NotNull InputStream streamOf(@NotNull ByteBuffer body) {
        return new ByteArrayInputStream(body.array(), body.position(), body.remaining());
    }

    private @NotNull ByteBuffer unpack(@NotNull InputStream in) throws IOException {
        int length = 0;
        try (in) {
            for (int more = 0; more >= 0; more = in.read(this.unpacked, length, this.unpacked.length - length)) {
                length += more;
                if (length == this.unpacked.length) {
                    this.unpacked = Arrays.copyOf(this.unpacked, length * 2);
                }
            }
        }
        return ByteBuffer.wrap(this.unpacked, 0, length);
    }

    private @NotNull ByteBuffer inflate(@NotNull ByteBuffer body) throws IOException {
        int length = 0;
        if (this.inflater == null) {
            this.inflater = new Inflater();
        }
        Inflater inflater = this.inflater;
        inflater.reset();
        try {
            inflater.setInput(body.array(), body.position(), body.remaining());
            while (!inflater.finished()) {
                if (length == this.unpacked.length) {
                    this.unpacked = Arrays.copyOf(this.unpacked, length * 2);
                }
                int more = inflater.inflate(this.unpacked, length, this.unpacked.length - length);
                if (more == 0 && !inflater.finished()) {
                    throw new IOException("The chunk ends too early");
                }
                length += more;
            }
        } catch (DataFormatException ex) {
            throw new IOException("The chunk is damaged", ex);
        }
        return ByteBuffer.wrap(this.unpacked, 0, length);
    }

    private static @Nullable ByteBuffer read(@NotNull FileChannel file, long from, int length) throws IOException {
        checkPlace(file, from, length);
        return read(file, from, ByteBuffer.allocate(length));
    }

    private static void checkPlace(@NotNull FileChannel file, long from, int length) throws IOException {
        if (length < 0 || from + length > file.size() + SECTOR) {
            throw new IOException("A place outside the file");
        }
    }

    private static @Nullable ByteBuffer read(@NotNull FileChannel file, long from, @NotNull ByteBuffer buffer)
            throws IOException {
        while (buffer.hasRemaining()) {
            if (file.read(buffer, from + buffer.position()) < 0) {
                return null;
            }
        }
        return buffer;
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(20);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped while reading", ex);
        }
    }
}
