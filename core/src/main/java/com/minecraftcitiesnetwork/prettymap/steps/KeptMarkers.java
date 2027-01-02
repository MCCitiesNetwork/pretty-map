package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups.Made;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The markers that a layer has for things of another plugin that say everything about themselves, such as warps. Only what is
 * different from the last time becomes a marker again. For one thread only.
 *
 * @param <F> what is known of a thing, equal when nothing has changed
 */
public final class KeptMarkers<F> {

    /**
     * What was read of a thing that shows.
     *
     * @param of the id of what it is a part of, such as a claim, or its own one. All parts are read at the same time and lie in one world
     * @param id different for each in its world
     */
    public record Found<F>(@NotNull String of, @NotNull Where where, @NotNull String id, @NotNull F facts) {
    }

    /** Makes markers. */
    @FunctionalInterface
    public interface Look<F> {

        /** Null when it must not be shown. */
        @Nullable Marker of(@NotNull List<String> worlds, @NotNull F facts);
    }

    private final MarkerLayer layer;
    private final MarkerGroups<String> groups = new MarkerGroups<>();
    private Look<F> look;

    public KeptMarkers(@NotNull MarkerLayer layer) {
        this.layer = layer;
    }

    /**
     * Shows what was read.
     *
     * @param worlds those that are loaded. What was in another one stays, as nobody can say anything of it now
     * @param asked  the ids of what was looked for, or null when everything was read. What was not found is gone
     * @param look   another one than the last time makes all markers anew, so everything has to be read then
     */
    public void show(@NotNull Set<Key> worlds, @Nullable Set<String> asked, @NotNull List<Found<F>> found, @NotNull Look<F> look) {
        this.groups.begin(asked == null && look != this.look);
        Map<String, List<Found<F>>> things = new LinkedHashMap<>();
        found.forEach(one -> things.computeIfAbsent(one.of, any -> new ArrayList<>(1)).add(one));
        things.forEach((of, parts) -> {
            if (this.groups.isSame(of, parts)) {
                return;
            }
            Where where = parts.getFirst().where;
            List<Made> markers = new ArrayList<>(parts.size());
            for (Found<F> part : parts) {
                Marker marker = look.of(where.names(), part.facts);
                if (marker != null) {
                    markers.add(new Made(this.layer, part.id, marker));
                }
            }
            this.groups.show(of, where.world(), parts, markers);
        });
        this.groups.end(worlds, asked);
        if (asked == null) {
            this.look = look;
        }
    }
}
