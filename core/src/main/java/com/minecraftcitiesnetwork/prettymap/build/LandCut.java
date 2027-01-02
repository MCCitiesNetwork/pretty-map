package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import java.util.BitSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a {@link Land} leaves out of patches.
 *
 * @param land null when everything is drawn
 */
record LandCut(@Nullable Land land) {

    /** The number of a patch that is drawn as a whole. */
    static final int WHOLE = 0;
    /** The number of a patch of which nothing is drawn. */
    static final int NOTHING = 1;
    static final LandCut NONE = new LandCut(null);

    private static final int WIDE = Patch.SIZE + 2 * PatchBuilder.MARGIN;
    /** Only where the land ends between two of these, all columns have to be looked at. */
    private static final int STEP = 16;

    /** A number for what is left out of a patch and what lies around it. Another cut has another number. */
    int number(int patchX, int patchZ) {
        if (this.land == null) {
            return WHOLE;
        }
        int all = 0;
        int inside = 0;
        for (int z = 0; z <= WIDE; z += STEP) {
            for (int x = 0; x <= WIDE; x += STEP) {
                all++;
                inside += holds(patchX, patchZ, Math.min(x, WIDE - 1), Math.min(z, WIDE - 1)) ? 1 : 0;
            }
        }
        if (inside == 0 || inside == all) {
            return inside == 0 ? NOTHING : WHOLE;
        }
        int number = leftOut(patchX, patchZ).hashCode();
        return number == WHOLE || number == NOTHING ? -1 : number;
    }

    /** The columns to leave out, row by row, of a patch and what lies around it. */
    @NotNull BitSet leftOut(int patchX, int patchZ) {
        BitSet out = new BitSet(WIDE * WIDE);
        for (int i = 0; i < WIDE * WIDE; i++) {
            out.set(i, !holds(patchX, patchZ, i % WIDE, i / WIDE));
        }
        return out;
    }

    private boolean holds(int patchX, int patchZ, int x, int z) {
        return this.land == null || this.land.holds(patchX * Patch.SIZE - PatchBuilder.MARGIN + x,
                patchZ * Patch.SIZE - PatchBuilder.MARGIN + z);
    }
}
