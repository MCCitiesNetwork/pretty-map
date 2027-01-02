package com.minecraftcitiesnetwork.prettymap.lands;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What lands and nations have in common. Money, people, allies and enemies are empty when nobody is to be told: nobody asked
 * Lands for them.
 *
 * @param id      always the same for the same one, also when it gets another name
 * @param name    without colours
 * @param tag     a short name that some have besides, or empty
 * @param colour  the one that Lands gives it, or null
 * @param owner   null for what belongs to the server
 * @param members with the owner
 * @param founded in milliseconds, or 0
 * @param level   the name of its level, or empty
 * @param bank    null when it is not told
 * @param people  all who are in it
 * @param allies  ids of lands and nations, as are the enemies
 */
record Facts(@NotNull String id, @NotNull String name, @NotNull String tag, @Nullable Integer colour, @Nullable UUID owner, int members,
             long founded, @NotNull String level, @Nullable Double bank, @NotNull List<UUID> people, @NotNull List<String> allies,
             @NotNull List<String> enemies) {
}
