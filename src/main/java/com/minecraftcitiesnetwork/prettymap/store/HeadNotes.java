package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.PlacedHead;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import org.jetbrains.annotations.NotNull;

/** Which heads of players stand in a world, and up to when its region files were read for that. Only the thread of the map uses it. */
public final class HeadNotes {

    /**
     * What is known of a region.
     *
     * @param area    another number for each other part of it that is on the map
     * @param readAt  when the last of its chunks was saved that was read, in seconds
     */
    public record Note(int area, int readAt, @NotNull List<PlacedHead> heads) {
    }

    private final NoteFile file;

    /** @param map the folder in which the map of the world lies */
    public HeadNotes(@NotNull Path map) throws IOException {
        this.file = new NoteFile(map.resolve("heads.log"));
    }

    /** All that can be read. A region without a note is read again. */
    public @NotNull Map<ChunkPlace, Note> read(@NotNull Logger logger) {
        Map<ChunkPlace, Note> all = new HashMap<>();
        for (ChunkPlace region : this.file.places()) {
            try {
                all.put(region, note(this.file.note(region)));
            } catch (IOException | RuntimeException ex) {
                logger.log(Level.FINE, "Looks for all heads in region " + region + " again", ex);
            }
        }
        return all;
    }

    private static @NotNull Note note(byte @NotNull [] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int area = in.readInt();
            int readAt = in.readInt();
            List<PlacedHead> heads = new ArrayList<>();
            if (in.available() > 0) {
                try (DataInputStream list = new DataInputStream(new InflaterInputStream(in))) {
                    for (int left = list.readInt(); left > 0; left--) {
                        heads.add(new PlacedHead(list.readInt(), list.readInt(), list.readInt(), list.readUTF()));
                    }
                }
            }
            return new Note(area, readAt, List.copyOf(heads));
        }
    }

    public void write(@NotNull Map<ChunkPlace, Note> fresh) throws IOException {
        Map<ChunkPlace, byte[]> notes = new HashMap<>();
        for (Map.Entry<ChunkPlace, Note> one : fresh.entrySet()) {
            notes.put(one.getKey(), bytes(one.getValue()));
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
        if (!note.heads.isEmpty()) {
            try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
                    DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
                out.writeInt(note.heads.size());
                for (PlacedHead head : note.heads) {
                    out.writeInt(head.x());
                    out.writeInt(head.y());
                    out.writeInt(head.z());
                    out.writeUTF(head.skin());
                }
            }
        }
        return bytes.toByteArray();
    }
}
