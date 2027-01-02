package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import org.jetbrains.annotations.Nullable;

/**
 * One square of the map, 64 x 64 cells. A cell is 2^level blocks wide.
 *
 * @param content the blocks or cells as the page reads them, or null when there is nothing in it. It lies in the memory
 *                of the builder, and is only good until that draws the next patch
 */
public record Piece(int level, int x, int z, @Nullable ByteBuffer content) {

    public static final int CELLS = 64;
    /** With one more cell on each side, so that the page sees what lies next to it. */
    public static final int WIDE = CELLS + 2;
}
