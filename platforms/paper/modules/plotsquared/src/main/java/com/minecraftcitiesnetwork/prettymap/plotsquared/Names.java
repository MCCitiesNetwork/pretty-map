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
        return this.found.computeIfAbsent(player, id -> {
            String name = this.quick.apply(id);
            String other = name == null ? this.slow.apply(id) : name;
            return other == null ? "" : other;
        });
    }

    /** Looks for players who have another name by now. Returns whether there was one. */
    boolean refresh() {
        boolean isNew = false;
        for (Map.Entry<UUID, String> player : this.found.entrySet()) {
            String now = this.quick.apply(player.getKey());
            if (now != null && !now.equals(player.getValue())) {
                player.setValue(now);
                isNew = true;
            }
        }
        return isNew;
    }
}
