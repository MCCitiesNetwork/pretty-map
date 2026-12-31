package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import org.jetbrains.annotations.NotNull;

/**
 * The designs of banners by number, all in one file. Many of them are packed together, as they are much alike. There is no file until
 * there is a design. Only the thread that draws uses it.
 */
public final class BannerBook {

    /** So many are packed together. With one more all of those are written again. */
    private static final int TOGETHER = 256;
    /** Browsers know whole numbers only up to 53 bits, and the sum of the pictures takes 32. */
    private static final int MOST_SALT = 1 << 20;
    private static final ChunkPlace SALT = new ChunkPlace(-1, 0);

    private final NoteFile notes;
    private final long salt;

    /** @param to gets all designs in the order of their numbers */
    public BannerBook(@NotNull Path file, @NotNull Consumer<String> to) throws IOException {
        this.notes = new NoteFile(file);
        List<String> all = new ArrayList<>();
        byte[] salt = this.notes.note(SALT);
        int count = this.notes.places().size() - (salt == null ? 0 : 1);
        for (int i = 0; i < count; i++) {
            byte[] note = this.notes.note(new ChunkPlace(i, 0));
            if (note == null || all.size() != i * TOGETHER) {
                salt = null;
                break;
            }
            all.addAll(unpack(note));
        }
        if (salt == null) {
            // What browsers know of designs that are lost must not be taken for others that get their numbers
            this.salt = ThreadLocalRandom.current().nextInt(1, MOST_SALT);
            this.notes.clear();
            write(all, 0);
        } else {
            this.salt = ByteBuffer.wrap(salt).getInt();
        }
        all.forEach(to);
    }

    /** Another one for each file, so that no browser takes the designs of an older map for those of this one. From 1 to 2^20. */
    public long salt() {
        return this.salt;
    }

    /** @param all in the order of their numbers, and none with a break between lines. @param from the first one that is new */
    public void write(@NotNull List<String> all, int from) throws IOException {
        if (from >= all.size()) {
            return;
        }
        if (this.notes.note(SALT) == null) {
            this.notes.put(SALT, ByteBuffer.allocate(Integer.BYTES).putInt((int) this.salt).array());
        }
        Map<ChunkPlace, byte[]> changed = new HashMap<>();
        for (int i = from / TOGETHER; i * TOGETHER < all.size(); i++) {
            changed.put(new ChunkPlace(i, 0), pack(all.subList(i * TOGETHER, Math.min(all.size(), (i + 1) * TOGETHER))));
        }
        this.notes.put(changed);
    }

    private static byte @NotNull [] pack(@NotNull List<String> designs) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
                DeflaterOutputStream out = new DeflaterOutputStream(bytes, deflater)) {
            out.write(String.join("\n", designs).getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static @NotNull List<String> unpack(byte @NotNull [] note) throws IOException {
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(note))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
