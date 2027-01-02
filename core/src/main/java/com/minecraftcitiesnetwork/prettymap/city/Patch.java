package com.minecraftcitiesnetwork.prettymap.city;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/** What is drawn of one patch of land: all of it, or only the pieces and the ground that are different now. */
public record Patch(@NotNull List<Piece> pieces, @NotNull List<Ground> ground) {

    /** Blocks along each side of a patch. */
    public static final int SIZE = 256;

    /**
     * The highest thing on every 8 x 8 blocks of a rectangle: its height above the bottom of the world (0: nothing) and
     * its colour. Everything is counted in such spots, from the first one of the patch.
     *
     * @param floating what is in the air above that, as {@link Floating} packs it, or 0
     */
    public record Ground(int x, int z, int wide, short @NotNull [] heights, int @NotNull [] colours,
                         long @NotNull [] floating) {

        public static final int SPOT = 8;
        public static final int SPOTS = SIZE / SPOT;
    }
}
