package com.minecraftcitiesnetwork.prettymap.towny;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What towns and nations have in common. What the owner of the server does not want to be told is not in here: nobody asked
 * Towny for it.
 *
 * @param name      as in commands
 * @param colour    the one that Towny gives it, or null
 * @param leader    the mayor, or the leader of the nation. Null when that is not told or there is none
 * @param founded   in milliseconds, or 0
 * @param isPublic  whether everybody may know where its spawn is
 * @param canVisit  whether everybody may go there with a command
 * @param spawn     only when that is public
 * @param board     as Towny has it, with colours, or null
 * @param money     null when it is not told
 * @param names     of its residents, or empty when they are not told
 * @param ranks     who has each rank, or empty when they are not told
 */
record Facts(@NotNull UUID id, @NotNull String name, @Nullable Integer colour, @Nullable String leader, int residents,
             long founded, boolean isOpen, boolean isPublic, boolean isPeaceful, boolean canVisit, @Nullable Spot spawn,
             @Nullable String board, @Nullable Money money, @NotNull List<String> names,
             @NotNull Map<String, List<String>> ranks, @NotNull List<UUID> allies, @NotNull List<UUID> enemies) {

    /** @param world its name on the server */
    record Spot(@NotNull String world, double x, double y, double z) {
    }

    /**
     * @param bank    null when there is no economy
     * @param isShare whether the tax is a percentage
     * @param upkeep  of a day, or null for nations and where nobody pays any
     */
    record Money(@Nullable Double bank, double tax, boolean isShare, @Nullable Double upkeep) {
    }

    /** The name as people write it. */
    @NotNull String title() {
        return this.name.replace('_', ' ');
    }
}
