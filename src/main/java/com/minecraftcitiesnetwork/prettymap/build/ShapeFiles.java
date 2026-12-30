package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.store.GrowingFile;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the block shapes: for the page, and so that the kinds of block keep their numbers. While a new map is drawn
 * new kinds of block turn up all the time, so the files are only made when a page needs them, or when it is time to
 * save.
 */
public final class ShapeFiles {

    /** Raise it when the same blocks are drawn in another way, such as in other colours from afar: then all is drawn anew. */
    static final int STYLE = 6;
    /** The file that every map has: the kinds of block, in the order of their numbers. */
    public static final String NAMES = "blocks.txt";

    private final Path folder;
    private final GrowingFile shapesFile = new GrowingFile();
    private final GrowingFile texturesFile = new GrowingFile();
    /** How the kinds look that the names on disk know. Only the thread that draws uses it. */
    private DrawnLooks noted;
    /** Null until the start. */
    private volatile BlockShapes shapes;
    // Guarded by this
    private int shown;
    private long version;

    public ShapeFiles(@NotNull Path folder) {
        this.folder = folder;
    }

    /** The kinds of block met before, in the order of their numbers. */
    @NotNull List<String> known() throws IOException {
        Path names = names(this.folder);
        return Files.exists(names) ? Files.readAllLines(names) : List.of();
    }

    private static @NotNull Path names(@NotNull Path folder) {
        return folder.resolve(NAMES);
    }

    /** Shows the shapes after a start, or when the resource packs are others. */
    void start(@NotNull BlockShapes shapes) throws IOException {
        // Older versions also wrote what pages get from memory, and nobody ever read it there
        Files.deleteIfExists(this.folder.resolve("shapes.json.gz"));
        Files.deleteIfExists(this.folder.resolve("textures.gz"));
        // They also noted here for all worlds how blocks look. Without it they draw all anew, should they come back
        Files.deleteIfExists(this.folder.resolve("looks.txt"));
        Pack.write(names(this.folder), (String.join("\n", shapes.names()) + "\n").getBytes(StandardCharsets.UTF_8));
        this.noted = DrawnLooks.of(shapes, shapes.count());
        synchronized (this) {
            this.shapes = shapes;
            this.shown = 0;
            showIfGrown();
        }
    }

    /**
     * Has to come before pieces with new kinds of block: a number must never get lost once a piece uses it. Returns how all those
     * with a name on disk look.
     */
    @NotNull DrawnLooks noteNames(@NotNull BlockShapes shapes) throws IOException {
        if (shapes.count() > this.noted.count()) {
            List<String> names = shapes.names();
            Files.writeString(names(this.folder), String.join("\n", names.subList(this.noted.count(), names.size())) + "\n",
                    StandardOpenOption.APPEND);
            this.noted = DrawnLooks.of(shapes, names.size());
        }
        return this.noted;
    }

    /** Makes the files for the page again when there are new kinds of block. */
    synchronized void showIfGrown() throws IOException {
        BlockShapes shapes = this.shapes;
        if (shapes == null || shapes.count() == this.shown) {
            return;
        }
        int count = shapes.count();
        byte[] json = shapes.json().getBytes(StandardCharsets.UTF_8);
        byte[] textures = shapes.textures();
        CRC32 sum = new CRC32();
        sum.update(json);
        sum.update(textures);
        if (sum.getValue() != this.version) {
            this.shapesFile.show(sum.getValue(), json);
            this.texturesFile.show(sum.getValue(), textures);
        }
        this.version = sum.getValue();
        this.shown = count;
    }

    /** Is another number when the shapes are others. Those that any piece needs so far are in the files then. */
    public synchronized long version() throws IOException {
        showIfGrown();
        return this.version;
    }

    /** One of the two files for a page, or null when it is not there yet. The version before may be all it needs. */
    public @Nullable MapFile read(@NotNull String name, long wanted, long has) throws IOException {
        return (name.equals("textures.gz") ? this.texturesFile : this.shapesFile).read(wanted, has);
    }
}
