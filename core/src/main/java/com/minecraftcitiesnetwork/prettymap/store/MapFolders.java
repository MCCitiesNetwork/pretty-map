package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;

/**
 * Where the drawn map of each world lies. The first world ever drawn lies in the folder itself, beside the shapes that
 * all worlds share, and {@code world.txt} says which one that is. All others have a folder in {@code worlds}.
 */
public final class MapFolders {

    private final Path folder;
    private String first;

    public MapFolders(@NotNull Path folder) throws IOException {
        this.folder = folder;
        Path mark = mark();
        this.first = Files.exists(mark) ? Files.readString(mark).strip() : "";
    }

    private @NotNull Path mark() {
        return this.folder.resolve("world.txt");
    }

    /**
     * Where the map of a world lies in the folder: an empty text, or one that ends with a slash.
     *
     * @param isMain whether it stands first in the settings. Only then may it take over a map from before there was
     *               more than one world
     */
    public synchronized @NotNull String of(@NotNull String worldId, boolean isMain) throws IOException {
        if (this.first.isEmpty() && isMain) {
            Pack.write(mark(), worldId.getBytes(StandardCharsets.UTF_8));
            this.first = worldId;
        }
        return worldId.equals(this.first) ? "" : "worlds/" + worldId + "/";
    }
}
