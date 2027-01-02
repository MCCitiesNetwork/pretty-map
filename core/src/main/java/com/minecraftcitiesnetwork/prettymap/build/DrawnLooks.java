package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import org.jetbrains.annotations.NotNull;

/**
 * How blocks looked when a world was drawn. Each world keeps its own, in the same file as the patches that are drawn, so that no
 * kill can come between both.
 *
 * @param count       so many kinds of block it knows: those that were met by then
 * @param fingerprint of how they looked
 * @param style       {@link ShapeFiles#STYLE}
 */
record DrawnLooks(int count, long fingerprint, int style) {

    static @NotNull DrawnLooks of(@NotNull BlockShapes shapes, int count) {
        return new DrawnLooks(count, shapes.fingerprint(count), ShapeFiles.STYLE);
    }

    /** Whether all these blocks still look like that. */
    boolean areThoseOf(@NotNull BlockShapes shapes) {
        return this.count <= shapes.count() && equals(of(shapes, this.count));
    }
}
