package com.minecraftcitiesnetwork.prettymap.api;

import java.util.Map;
import net.kyori.adventure.key.Keyed;
import org.jetbrains.annotations.NotNull;

/**
 * Markers that are shown and hidden together. Changes reach open pages within about a second, however many are made in
 * that time, and only what is really different is sent. No method waits for that, so all of them are quick enough for
 * the main thread. Once the layer is deleted they do nothing.
 *
 * <p>A world is given as a {@link org.bukkit.World} or as its key. Markers in a world that is not on the map are kept,
 * but nobody sees them.
 */
public interface MarkerLayer {

    void setName(@NotNull String name);

    /** Layers with lower numbers stand first in the page's list and are drawn first. The default is 0. */
    void setOrder(int order);

    /** Whether people who have never used the switch of this layer see it. The default is true. */
    void setShownAtFirst(boolean isShown);

    /**
     * Whether the names of icons always show where there is room, whatever {@code icon-names} in {@code page.yml} says. For icons
     * that say little without their name, such as those of towns. The default is false: the owner of the server decides.
     */
    default void setNamesShown(boolean areShown) {
    }

    /**
     * Puts a marker on the map, in place of the one that had this id in this world.
     *
     * @param id any text of up to 128 characters
     */
    void put(@NotNull Keyed world, @NotNull String id, @NotNull Marker marker);

    /** Makes these the only markers of the layer in this world. Those that are the same as before cost nothing. */
    void replaceAll(@NotNull Keyed world, @NotNull Map<String, Marker> markers);

    void remove(@NotNull Keyed world, @NotNull String id);

    /** Removes the layer and all its markers. */
    void delete();
}
