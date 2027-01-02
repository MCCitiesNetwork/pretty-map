package com.minecraftcitiesnetwork.prettymap.lands;

import org.jetbrains.annotations.NotNull;

/**
 * What Lands tells of a nation.
 *
 * @param capital the id of a land
 */
record NationFacts(@NotNull Facts facts, @NotNull String capital) {
}
