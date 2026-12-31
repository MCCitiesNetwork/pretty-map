package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The names of players. For one thread only. */
final class Names {

    private final Function<UUID, @Nullable String> quick;
    private final Function<UUID, @Nullable String> slow;
    private final Map<UUID, String> found = new HashMap<>();

    /**
     * @param quick what PlotSquared has in memory, which also knows of players with a new name
     * @param slow  may read a file, so it is asked only once for each player
     */
    Names(@NotNull Function<UUID, @Nullable String> quick, @NotNull Function<UUID, @Nullable String> slow) {
        this.quick = quick;
        this.slow = slow;
    }

    /** Empty for a player whose name nobody knows. */
    @NotNull String of(@NotNull UUID player) {
        String now = this.quick.apply(player);
        if (now != null) {
            this.found.put(player, now);
            return now;
        }
        return this.found.computeIfAbsent(player, id -> {
            String name = this.slow.apply(id);
            return name == null ? "" : name;
        });
    }
}
