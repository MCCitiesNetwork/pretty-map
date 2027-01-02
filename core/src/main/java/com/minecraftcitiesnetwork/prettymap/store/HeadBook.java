package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;

/**
 * What heads of players look like, all in one file, as each takes less than a tenth of a block of the disk. The number of a head comes
 * from what it wears, so it stands for the same one on every map, and browsers can keep it for good. Any thread may ask.
 */
public final class HeadBook {

    /** So many bytes each has when it is unpacked. */
    private final int size;
    private final NoteFile notes;

    public HeadBook(@NotNull Path file, int size) throws IOException {
        this.size = size;
        this.notes = new NoteFile(file);
    }

    /** From 0 up. Two skins with the same number are so rare that the second one is simply never shown. */
    public static int numberOf(@NotNull String skin) {
        CRC32 sum = new CRC32();
        sum.update(skin.getBytes(StandardCharsets.UTF_8));
        return (int) sum.getValue() & Integer.MAX_VALUE;
    }

    private static @NotNull ChunkPlace place(int number) {
        return new ChunkPlace(number, 0);
    }

    public synchronized boolean holds(@NotNull String skin) {
        byte[] note = this.notes.note(place(numberOf(skin)));
        return note != null && skin.equals(nameIn(ByteBuffer.wrap(note)));
    }

    /** Whether its number stands for this skin or for none yet. */
    public synchronized boolean hasRoomFor(@NotNull String skin) {
        return this.notes.note(place(numberOf(skin))) == null || holds(skin);
    }

    public synchronized int count() {
        return this.notes.places().size();
    }

    private static @NotNull String nameIn(@NotNull ByteBuffer note) {
        byte[] name = new byte[note.getShort()];
        note.get(name);
        return new String(name, StandardCharsets.UTF_8);
    }

    /** Returns whether it is in the book now. Not when another skin has the same number. */
    public synchronized boolean put(@NotNull String skin, byte @NotNull [] dots) throws IOException {
        if (dots.length != this.size) {
            throw new IllegalArgumentException("not a head");
        }
        if (this.notes.note(place(numberOf(skin))) != null) {
            return holds(skin);
        }
        byte[] name = skin.getBytes(StandardCharsets.UTF_8);
        byte[] packed = pack(dots);
        this.notes.put(place(numberOf(skin)), ByteBuffer.allocate(Short.BYTES + name.length + packed.length)
                .putShort((short) name.length).put(name).put(packed).array());
        return true;
    }

    /** The heads with these numbers one after the other, as a file for a page. The place of one that is not here is empty, and then browsers must not keep the file. */
    public @NotNull MapFile read(@NotNull Collection<Integer> numbers) throws IOException {
        byte[] all = new byte[numbers.size() * this.size];
        int to = 0;
        boolean isWhole = true;
        for (int number : numbers) {
            byte[] note;
            synchronized (this) {
                note = this.notes.note(place(number));
            }
            if (note == null) {
                isWhole = false;
            } else {
                ByteBuffer in = ByteBuffer.wrap(note);
                nameIn(in);
                unpack(in, all, to);
            }
            to += this.size;
        }
        return new MapFile(Pack.zip(all), isWhole);
    }

    private static byte @NotNull [] pack(byte @NotNull [] dots) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true)) {
            deflater.setInput(dots);
            deflater.finish();
            byte[] part = new byte[dots.length];
            while (!deflater.finished()) {
                out.write(part, 0, deflater.deflate(part));
            }
        }
        return out.toByteArray();
    }

    private void unpack(@NotNull ByteBuffer packed, byte @NotNull [] into, int at) throws IOException {
        try (Inflater inflater = new Inflater(true)) {
            inflater.setInput(packed);
            int done = 0;
            for (int more = 1; done < this.size && more > 0; done += more) {
                more = inflater.inflate(into, at + done, this.size - done);
            }
            if (done < this.size) {
                throw new IOException("A head is damaged");
            }
        } catch (DataFormatException ex) {
            throw new IOException("A head is damaged", ex);
        }
    }
}
