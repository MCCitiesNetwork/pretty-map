package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Notes that are written down at once, so that a larger file need not be written each time something changes. When the
 * server is killed, they say what that file does not know yet.
 */
public final class Journal {

    private final Path file;
    /** How many numbers make up a note. */
    private final int size;
    private boolean isEmpty;

    public Journal(@NotNull Path file, int size) {
        this.file = file;
        this.size = size;
        this.isEmpty = Files.notExists(file);
    }

    /** What was noted since the last time it was cleared. A note that was only half written is left out. */
    public @NotNull List<int[]> read() throws IOException {
        List<int[]> notes = new ArrayList<>();
        if (this.isEmpty) {
            return notes;
        }
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(this.file));
        while (in.remaining() >= this.size * 4) {
            int[] note = new int[this.size];
            in.asIntBuffer().get(note);
            in.position(in.position() + this.size * 4);
            notes.add(note);
        }
        return notes;
    }

    /** Adds one or more notes, one after the other. */
    public void add(int @NotNull ... numbers) throws IOException {
        if (numbers.length == 0) {
            return;
        }
        ByteBuffer out = ByteBuffer.allocate(numbers.length * 4);
        out.asIntBuffer().put(numbers);
        Files.createDirectories(this.file.getParent());
        this.isEmpty = false;
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            // A full disk or a kill may have left a part of a note at the end. Behind it all others would be read wrongly
            channel.position(channel.size() - channel.size() % (this.size * 4L));
            while (out.hasRemaining()) {
                channel.write(out);
            }
        }
    }

    public void clear() throws IOException {
        if (!this.isEmpty) {
            Files.deleteIfExists(this.file);
            this.isEmpty = true;
        }
    }
}
