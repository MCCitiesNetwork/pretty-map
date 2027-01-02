package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.PropShapes;
import com.minecraftcitiesnetwork.prettymap.store.GrowingFile;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Keeps the models of props for the page, and their names, so that they keep their numbers. */
public final class PropFiles {

    private final Path names;
    private final GrowingFile content = new GrowingFile();
    private final PropShapes shapes;
    /** How many the names on disk know. Only the thread that draws uses it. */
    private int noted;
    // Guarded by this
    private boolean isStarted;
    private int shown;
    private long version;

    public PropFiles(@NotNull Path folder) throws IOException {
        this.names = folder.resolve("props.txt");
        // Older versions also wrote what pages get from memory
        Files.deleteIfExists(folder.resolve("props.gz"));
        this.shapes = new PropShapes(NameFile.read(this.names, number -> ""));
        this.noted = this.shapes.count();
        byte[] whole = this.shapes.names().stream().map(name -> name + "\n").collect(Collectors.joining()).getBytes(StandardCharsets.UTF_8);
        if (Files.exists(this.names) && !Arrays.equals(whole, Files.readAllBytes(this.names))) {
            // Or the next name would be written right behind half a one
            Pack.write(this.names, whole);
        }
    }

    int numberOf(@NotNull String look) {
        return this.shapes.numberOf(look);
    }

    /** Has to come before pieces with new models: a number must never get lost once a piece uses it. */
    void noteNames() throws IOException {
        List<String> all = this.shapes.names();
        if (all.size() > this.noted) {
            Files.writeString(this.names, String.join("\n", all.subList(this.noted, all.size())) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            this.noted = all.size();
        }
    }

    /** Goes by these resource packs from now on. */
    synchronized void start(@NotNull Assets assets) {
        this.shapes.use(assets);
        this.isStarted = true;
        this.shown = 0;
    }

    /** Is another number when the models are others. 0: there are none. */
    public synchronized long version() throws IOException {
        int count = this.shapes.count();
        if (this.isStarted && count != this.shown) {
            byte[] now = this.shapes.content();
            CRC32 sum = new CRC32();
            sum.update(now);
            if (sum.getValue() != this.version) {
                this.content.show(sum.getValue(), now);
            }
            this.version = sum.getValue();
            this.shown = count;
        }
        return this.version;
    }

    public @Nullable MapFile read(long wanted, long has) throws IOException {
        return this.content.read(wanted, has);
    }
}
