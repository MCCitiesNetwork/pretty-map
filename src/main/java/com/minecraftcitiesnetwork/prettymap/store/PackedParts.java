package com.minecraftcitiesnetwork.prettymap.store;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads a file of several gzip parts, one after the other, and tells where each lies, so that it can be read alone later on. For everybody else such a file is one gzip like
 * any other: whoever unpacks it gets all parts in a row.
 */
public final class PackedParts implements Closeable {

    /** Where a part lies in the file. */
    public record Spot(long start, int length) {
    }

    private static final int HEAD = 10;
    private static final int TAIL = 8;

    private final InputStream in;
    private final Inflater inflater = new Inflater(true);
    private final byte[] packed = new byte[8192];
    private final byte[] plain = new byte[16384];
    /** What was read of the file, but does not belong to the parts before. */
    private int from;
    private int until;
    private long read;
    private Spot last = new Spot(0, 0);

    public PackedParts(@NotNull Path file) throws IOException {
        this.in = new BufferedInputStream(Files.newInputStream(file), 1 << 16);
    }

    /** Reads one part alone. */
    public static byte @NotNull [] read(@NotNull Path file, @NotNull Spot spot) throws IOException {
        try (PackedParts parts = new PackedParts(file)) {
            parts.in.skipNBytes(spot.start);
            return parts.next();
        }
    }

    /** Writes the parts of a file. */
    @FunctionalInterface
    public interface Content {

        void writeTo(@NotNull Writer parts) throws IOException;
    }

    /** Makes a file of parts. Some of them can come from the file that it replaces, as they are and without unpacking them. */
    public static final class Writer {

        private final OutputStream out;
        private final @Nullable FileChannel before;
        private long position;

        private Writer(@NotNull OutputStream out, @Nullable FileChannel before) {
            this.out = out;
            this.before = before;
        }

        public @NotNull Spot add(byte @NotNull [] content) throws IOException {
            return addPacked(Pack.zip(content));
        }

        public @NotNull Spot copy(@NotNull Spot spot) throws IOException {
            if (this.before == null) {
                throw new NoSuchFileException("The file from before is gone");
            }
            ByteBuffer part = ByteBuffer.allocate(spot.length);
            while (part.hasRemaining()) {
                if (this.before.read(part, spot.start + part.position()) < 0) {
                    throw new EOFException("The file ends within a part");
                }
            }
            return addPacked(part.array());
        }

        private @NotNull Spot addPacked(byte @NotNull [] packed) throws IOException {
            this.out.write(packed);
            this.position += packed.length;
            return new Spot(this.position - packed.length, packed.length);
        }
    }

    /** Writes the file in one go, so that nobody ever reads half of one. */
    public static void write(@NotNull Path file, @NotNull Content content) throws IOException {
        Pack.write(file, out -> {
            try (FileChannel before = Files.exists(file) ? FileChannel.open(file) : null) {
                content.writeTo(new Writer(out, before));
            }
        });
    }

    public boolean hasNext() throws IOException {
        return this.from < this.until || fill();
    }

    private boolean fill() throws IOException {
        int more = this.in.read(this.packed);
        this.from = 0;
        this.until = Math.max(more, 0);
        this.read += this.until;
        return more > 0;
    }

    private int nextByte() throws IOException {
        if (!hasNext()) {
            throw new EOFException("The file ends within a part");
        }
        return this.packed[this.from++] & 0xFF;
    }

    private long position() {
        return this.read - (this.until - this.from);
    }

    /** Where the part lies that came last. */
    public @NotNull Spot last() {
        return this.last;
    }

    /** What stands in the next part. */
    public byte @NotNull [] next() throws IOException {
        long start = position();
        // Our own files have none of the fields that a gzip may have here
        if (nextByte() != 0x1F || nextByte() != 0x8B || nextByte() != 8 || nextByte() != 0) {
            throw new ZipException("Not a gzip of the map");
        }
        for (int i = 4; i < HEAD; i++) {
            nextByte();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(this.plain.length);
        CRC32 sum = new CRC32();
        this.inflater.reset();
        try {
            while (!this.inflater.finished()) {
                if (this.inflater.needsInput()) {
                    if (!hasNext()) {
                        throw new EOFException("The file ends within a part");
                    }
                    this.inflater.setInput(this.packed, this.from, this.until - this.from);
                    this.from = this.until;
                }
                int count = this.inflater.inflate(this.plain);
                if (count == 0 && this.inflater.needsDictionary()) {
                    throw new ZipException("Not a gzip of the map");
                }
                sum.update(this.plain, 0, count);
                out.write(this.plain, 0, count);
            }
        } catch (DataFormatException ex) {
            throw new ZipException(ex.getMessage());
        }
        this.from = this.until - this.inflater.getRemaining();
        long tail = 0;
        for (int i = 0; i < TAIL; i++) {
            tail |= (long) nextByte() << i * 8;
        }
        if ((int) tail != (int) sum.getValue() || (int) (tail >>> 32) != out.size()) {
            throw new ZipException("A part of the file is damaged");
        }
        this.last = new Spot(start, (int) (position() - start));
        return out.toByteArray();
    }

    @Override
    public void close() throws IOException {
        this.inflater.end();
        this.in.close();
    }
}
