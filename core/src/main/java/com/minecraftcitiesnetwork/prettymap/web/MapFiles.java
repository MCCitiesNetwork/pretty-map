package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.IOException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Where the server gets the files of the map. */
@FunctionalInterface
public interface MapFiles {

    /**
     * Returns null when there is no such file.
     *
     * @param path   its place in the folder of the map, one of those that {@code docs/map-format.md} describes
     * @param wanted the version the page asks for, or -1
     * @param has    the version the page has already, or -1. The answer may then be only what is different
     */
    @Nullable MapFile read(@NotNull String path, long wanted, long has) throws IOException;
}
