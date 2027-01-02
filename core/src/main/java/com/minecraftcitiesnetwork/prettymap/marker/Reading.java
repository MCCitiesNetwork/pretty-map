package com.minecraftcitiesnetwork.prettymap.marker;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * What was read from the owner's files. Nobody sees it before {@code show} was run.
 *
 * @param problems what is wrong with whatever had to be left out
 */
public record Reading(@NotNull List<String> problems, @NotNull Runnable show) {
}
