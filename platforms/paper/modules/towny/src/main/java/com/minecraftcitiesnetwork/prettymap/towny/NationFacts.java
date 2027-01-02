package com.minecraftcitiesnetwork.prettymap.towny;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What Towny tells of a nation. */
record NationFacts(@NotNull Facts facts, @Nullable UUID capital) {
}
