package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A map that players hold in their hands or hang into a frame, as the server saves it. */
public final class SavedMap {

    /** So many dots it has to each side. */
    public static final int SIDE = 128;
    public static final int DOTS = SIDE * SIDE;
    /** Its dots take 16 kB, and nothing else in there is long. */
    private static final int MOST = 1 << 20;

    private SavedMap() {
    }

    /** Where the server keeps a map. @param folder that of all maps */
    public static @NotNull Path file(@NotNull Path folder, int map) {
        return folder.resolve(map + ".dat");
    }

    /**
     * The numbers of its colours, row by row from the north-west. Null when the file has none.
     *
     * @throws IOException also when the server is just writing it
     */
    public static byte @Nullable [] colours(@NotNull Path file) throws IOException {
        byte[] nbt;
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            nbt = in.readNBytes(MOST);
        }
        try {
            byte[] colours = new ChunkNbt().colours(ByteBuffer.wrap(nbt));
            return colours == null || colours.length != DOTS ? null : colours;
        } catch (RuntimeException ex) {
            throw new IOException("The file of a map is damaged", ex);
        }
    }
}
