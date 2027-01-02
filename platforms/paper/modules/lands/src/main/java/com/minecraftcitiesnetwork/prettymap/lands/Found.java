package com.minecraftcitiesnetwork.prettymap.lands;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** All that one look at Lands has found. */
record Found(@NotNull List<LandFacts> lands, @NotNull List<NationFacts> nations) {
}
