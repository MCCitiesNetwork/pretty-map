package com.minecraftcitiesnetwork.prettymap.city;

import java.util.BitSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What can be seen of a patch and its surroundings, as it was last drawn. With it a change costs only as much as the
 * place it is in, and without it the whole patch has to be worked out again.
 */
public final class PatchView {

    final int patchX;
    final int patchZ;
    final Sight sight;
    /** Every block, with those that are never seen marked as hidden. */
    final Columns blocks = new Columns(PatchBuilder.WIDE);
    /** The same in cells of 2 and of 4 blocks. */
    Columns cells2 = new Columns(PatchBuilder.WIDE / 2);
    Columns cells4 = new Columns(PatchBuilder.WIDE / 4);
    final Skin skin = new Skin();
    final OpenAir openAir = new OpenAir();
    /** Null until it is drawn for the first time. */
    @Nullable BiomeMap biomes;
    /** Cells of 2 and 4 blocks start at this layer. */
    int bottom = Columns.NOTHING;
    /** Columns that are left out, row by row, as if the world ended there. Null when there are none. */
    final @Nullable BitSet leftOut;

    public PatchView(int patchX, int patchZ, @NotNull WorldKind kind) {
        this(patchX, patchZ, Sight.of(kind), null);
    }

    /** @param leftOut the columns of the patch and its surroundings that are not drawn, row by row. Null: none */
    public PatchView(int patchX, int patchZ, @NotNull Sight sight, @Nullable BitSet leftOut) {
        this.leftOut = leftOut;
        this.patchX = patchX;
        this.patchZ = patchZ;
        this.sight = sight;
    }

    /** About how much memory it takes. */
    public int bytes() {
        return this.blocks.bytes() + this.cells2.bytes() + this.cells4.bytes() + Skin.bytes() + BiomeMap.bytes();
    }
}
