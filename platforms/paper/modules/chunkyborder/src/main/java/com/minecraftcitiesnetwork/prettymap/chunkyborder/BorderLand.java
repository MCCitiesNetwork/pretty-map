package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.prettymap.build.Land;
import org.jetbrains.annotations.NotNull;
import org.popcraft.chunky.shape.Shape;

/** The land inside a border. */
record BorderLand(@NotNull Shape border) implements Land {

    @Override
    public boolean holds(int blockX, int blockZ) {
        // Where the middle of the block is
        return this.border.isBounding(blockX + .5, blockZ + .5);
    }
}
