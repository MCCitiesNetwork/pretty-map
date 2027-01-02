package com.minecraftcitiesnetwork.prettymap.city;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Puts places together that are cheaper to work out as one, since each of them needs its surroundings as well. */
final class Gather {

    private Gather() {
    }

    /**
     * @param around how many columns around it each place needs
     * @param all    nothing outside of this counts
     */
    static @NotNull List<Box> together(@NotNull List<Box> places, int around, @NotNull Box all) {
        List<Box> left = new ArrayList<>(places);
        for (int i = 0; i < left.size(); i++) {
            for (int k = left.size() - 1; k > i; k--) {
                Box both = left.get(i).with(left.get(k));
                if (cost(both, around, all) <= cost(left.get(i), around, all) + cost(left.get(k), around, all)) {
                    left.set(i, both);
                    left.remove(k);
                    // It has grown, so others may fit now that did not before
                    k = left.size();
                }
            }
        }
        return left;
    }

    private static int cost(@NotNull Box place, int around, @NotNull Box all) {
        return place.grow(around).in(all).columns();
    }
}
