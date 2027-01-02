package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.List;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;

/**
 * A world as modules know it.
 *
 * @param names all that it can be called in settings, the usual one first
 */
public record Where(@NotNull Key world, @NotNull List<String> names) {

    public Where(@NotNull Key world, @NotNull String name) {
        this(world, List.of(name, world.asString()));
    }

    /** The usual one. */
    public @NotNull String name() {
        return this.names.getFirst();
    }
}
