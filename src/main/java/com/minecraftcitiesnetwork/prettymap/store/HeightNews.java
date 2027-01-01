package com.minecraftcitiesnetwork.prettymap.store;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * Which heights are others than pages know. Pages load whole places rather than hear of many single heights, and all of them again when that would be many
 * places. So this forgets what nobody will be told: new land has thousands of heights in each patch.
 */
public final class HeightNews {

    /** More changed heights than this are not told one by one. */
    private static final int MOST_HEIGHTS = 1000;
    private static final int MOST_PLACES = 16;

    private final List<long[]> heights = new ArrayList<>();
    private final Set<GroundMap.Place> places = new LinkedHashSet<>();
    private boolean areTooMany;

    void add(long at, int height, @NotNull GroundMap.Place place) {
        if (this.heights.size() < MOST_HEIGHTS) {
            this.heights.add(new long[] {at, height});
        } else {
            this.areTooMany = true;
        }
        add(place);
    }

    private void add(@NotNull GroundMap.Place place) {
        if (this.places.size() <= MOST_PLACES) {
            this.places.add(place);
        }
    }

    /** What the other one tells happened after all that is in here. */
    public void addAll(@NotNull HeightNews later) {
        this.areTooMany |= later.areTooMany || this.heights.size() + later.heights.size() > MOST_HEIGHTS;
        if (!this.areTooMany) {
            this.heights.addAll(later.heights);
        }
        later.places.forEach(this::add);
    }

    public boolean isEmpty() {
        return this.places.isEmpty();
    }

    /** Whether each height can be told on its own. */
    public boolean areFew() {
        return !this.areTooMany;
    }

    /**
     * When there are few: for each height that is another one now its place, row by row through all roofs and then all ground, and the
     * new number.
     */
    public @NotNull List<long[]> heights() {
        return this.areTooMany ? List.of() : List.copyOf(this.heights);
    }

    /** The places in which they lie, each once, or none when these are too many as well. */
    public @NotNull List<GroundMap.Place> places() {
        return this.places.size() > MOST_PLACES ? List.of() : List.copyOf(this.places);
    }
}
