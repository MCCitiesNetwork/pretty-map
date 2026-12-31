package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Sight;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * A world that is on the map.
 *
 * @param id      its name in addresses and folders
 * @param regions the folder with its region files
 * @param sight   what of it the map shows
 */
public record MapWorld(@NotNull String id, @NotNull Path regions, @NotNull MapArea area,
                       @NotNull Sight sight) {

    private static final Pattern ID = Pattern.compile("[a-z0-9_][a-z0-9_.-]*");

    public MapWorld {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not a name for a folder: " + id);
        }
    }

    public MapWorld(@NotNull String id, @NotNull Path regions, @NotNull MapArea area, @NotNull WorldKind kind) {
        this(id, regions, area, Sight.of(kind));
    }

    public @NotNull WorldKind kind() {
        return this.sight.kind();
    }

    /** What a world with this key is called: {@code the_nether}, or {@code plugin.arena} outside of Minecraft's own. */
    public static @NotNull String idOf(@NotNull String namespace, @NotNull String path) {
        String id = (namespace.equals("minecraft") ? path : namespace + "." + path).replace('/', '.');
        // No pattern, as this is asked for each marker that a plugin sets
        return id.startsWith(".") || id.startsWith("-") ? "_" + id : id;
    }
}
