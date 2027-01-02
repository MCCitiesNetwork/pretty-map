package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;

/** How high markers have to be. Any thread may ask, as this never asks the server for a world. */
public final class Roofs {

    /** Where the map knows no height yet. */
    private static final double SEA = 63;

    private final PrettyMapApi map;
    private volatile Map<String, Key> worlds = Map.of();

    public Roofs(@NotNull PrettyMapApi map) {
        this.map = map;
    }

    /** From now on only these are known, by their usual names. */
    public void use(@NotNull Collection<Where> worlds) {
        // Other plugins may write a name with other capitals, and the server does not mind
        Map<String, Key> now = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        worlds.forEach(world -> now.put(world.name(), world.world()));
        this.worlds = now;
    }

    public double at(@NotNull String world, int x, int z) {
        Key key = this.worlds.get(world);
        return key == null ? SEA : this.map.heights(key, x, z).map(heights -> (double) heights.roof()).orElse(SEA);
    }

    /** Whether the map has anything there. */
    public boolean isDrawn(@NotNull String world, int x, int z) {
        Key key = this.worlds.get(world);
        return key != null && this.map.heights(key, x, z).isPresent();
    }
}
