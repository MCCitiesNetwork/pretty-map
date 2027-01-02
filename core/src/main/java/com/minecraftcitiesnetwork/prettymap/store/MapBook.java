package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedMap;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What maps in item frames show, all in one file and each different picture once. The name of a picture comes from what is on it and from
 * chance, so it stands for the same one for good, and nobody can guess the name of one that hangs where nobody sees it. One thread writes,
 * and any may read.
 */
public final class MapBook {

    /**
     * What is known of a map.
     *
     * @param picture the name of what it shows, always an odd number
     * @param at      when its file was written that said so, in milliseconds. Below 0 the server told it, at the same time without the sign
     */
    public record Seen(long picture, long at) {
    }

    /** Neither a map nor a picture has these places: maps have their own number and 0, and pictures end with an odd number. */
    private static final ChunkPlace SALT = new ChunkPlace(-1, 0);
    private static final int SALT_BYTES = 16;

    private final NoteFile notes;
    private final byte[] salt;

    public MapBook(@NotNull Path file) throws IOException {
        this.notes = new NoteFile(file);
        byte[] known = this.notes.note(SALT);
        if (known == null) {
            // Without it the names in there mean nothing
            this.notes.clear();
            known = new byte[SALT_BYTES];
            new SecureRandom().nextBytes(known);
        }
        this.salt = known;
    }

    private static boolean isPicture(@NotNull ChunkPlace place) {
        return (place.z() & 1) != 0;
    }

    private static @NotNull ChunkPlace placeOf(long picture) {
        return new ChunkPlace((int) (picture >>> Integer.SIZE), (int) picture);
    }

    /** All maps by their numbers. */
    public @NotNull Map<Integer, Seen> maps() {
        Map<Integer, Seen> all = new HashMap<>();
        for (ChunkPlace place : this.notes.places()) {
            if (!isPicture(place) && !place.equals(SALT)) {
                ByteBuffer note = ByteBuffer.wrap(this.notes.note(place));
                all.put(place.x(), new Seen(note.getLong(), note.getLong()));
            }
        }
        return all;
    }

    public @NotNull Set<Long> pictures() {
        Set<Long> all = new HashSet<>();
        for (ChunkPlace place : this.notes.places()) {
            if (isPicture(place)) {
                all.add((long) place.x() << Integer.SIZE | place.z() & 0xffffffffL);
            }
        }
        return all;
    }

    /** @param colours as {@link SavedMap#colours} gives them */
    public long nameOf(byte @NotNull [] colours) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(this.salt);
            return ByteBuffer.wrap(digest.digest(colours)).getLong() | 1;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public boolean holds(long picture) {
        return this.notes.note(placeOf(picture)) != null;
    }

    /** Has to come before any map is said to show it. */
    public void put(long picture, byte @NotNull [] colours) throws IOException {
        if (this.notes.note(SALT) == null) {
            this.notes.put(SALT, this.salt);
        }
        this.notes.put(placeOf(picture), pack(colours));
    }

    public void note(int map, @NotNull Seen seen) throws IOException {
        this.notes.put(new ChunkPlace(map, 0), ByteBuffer.allocate(2 * Long.BYTES).putLong(seen.picture).putLong(seen.at).array());
    }

    public void remove(@NotNull Collection<Integer> maps, @NotNull Collection<Long> pictures) throws IOException {
        Map<ChunkPlace, byte[]> gone = new HashMap<>();
        maps.forEach(map -> gone.put(new ChunkPlace(map, 0), new byte[0]));
        pictures.forEach(picture -> gone.put(placeOf(picture), new byte[0]));
        if (!gone.isEmpty()) {
            this.notes.put(gone);
        }
    }

    /** Leaves nothing of it on the disk. Returns whether there was anything. */
    public boolean clear() throws IOException {
        if (this.notes.places().isEmpty()) {
            return false;
        }
        this.notes.clear();
        return true;
    }

    /** Null when it is not in here. */
    public byte @Nullable [] colours(long picture) throws IOException {
        byte[] note = isPicture(placeOf(picture)) ? this.notes.note(placeOf(picture)) : null;
        if (note == null) {
            return null;
        }
        byte[] colours = new byte[SavedMap.DOTS];
        try (Inflater inflater = new Inflater(true)) {
            inflater.setInput(note);
            int done = 0;
            for (int more = 1; done < colours.length && more > 0; done += more) {
                more = inflater.inflate(colours, done, colours.length - done);
            }
            if (done < colours.length) {
                throw new IOException("A picture of a map is damaged");
            }
        } catch (DataFormatException ex) {
            throw new IOException("A picture of a map is damaged", ex);
        }
        return colours;
    }

    private static byte @NotNull [] pack(byte @NotNull [] colours) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true)) {
            deflater.setInput(colours);
            deflater.finish();
            byte[] part = new byte[4096];
            while (!deflater.finished()) {
                out.write(part, 0, deflater.deflate(part));
            }
        }
        return out.toByteArray();
    }
}
