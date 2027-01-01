package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What Lands tells of a land.
 *
 * @param isListed whether Lands itself tells players of it. Only admin lands can be left out there
 * @param nation   the id of its nation, or null
 * @param spawn    where everybody can go with a command, or null
 * @param category empty for none
 * @param title    what it says to whoever enters, or empty
 * @param icon     the item it has as its icon, or null when it is not told or there is none
 * @param upkeep   null when it is not told or there is none
 * @param chunks   by the names of worlds: a number for each chunk as in {@code Blocks.at}, in any order
 */
record LandFacts(@NotNull Facts facts, @NotNull Kind kind, boolean isListed, @Nullable String nation, @Nullable Spot spawn,
                 @NotNull String category, @NotNull String title, @Nullable ItemIcon icon,
                 @Nullable Double upkeep, @NotNull Map<String, long[]> chunks) {

    boolean isPublic() {
        return this.spawn != null;
    }

    enum Kind {
        /** Of a player. */
        LAND,
        /** Of the server. */
        ADMIN,
        /** Small, and gone after a while. */
        CAMP
    }

    /** @param world its name on the server */
    record Spot(@NotNull String world, double x, double y, double z) {
    }
}
