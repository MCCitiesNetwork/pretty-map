package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the land from far away wears on top. Patches are drawn with the finest of these pictures, and this makes the coarser
 * ones: the four parts of a file become one part of a file of the next level.
 */
public final class FarPictures {

    /** Files of the first level that changed since the others were drawn. */
    private final Set<PieceStore.Key> changed = new HashSet<>();
    private final Picture picture = new Picture();

    /** Notes those that matter here. */
    public void note(@NotNull Collection<PieceStore.Key> files) {
        files.stream().filter(file -> file.level() == Picture.FIRST).forEach(this.changed::add);
    }

    /** Draws what shows a patch again even if it did not change, as nobody knows what is in the files. */
    public void touch(int patchX, int patchZ) {
        this.changed.add(new PieceStore.Key(Picture.FIRST, patchX >> 1, patchZ >> 1));
    }

    public boolean isChanged() {
        return !this.changed.isEmpty();
    }

    /** Draws the coarser pictures of what changed, and returns the files that are different now. */
    public @NotNull List<PieceStore.Key> draw(@NotNull PieceStore store) throws IOException {
        List<PieceStore.Key> different = new ArrayList<>();
        Set<PieceStore.Key> files = Set.copyOf(this.changed);
        // All the way up even if one comes out the same: after the server was killed only some of them may be behind
        for (int level = Picture.FIRST; level < Picture.LAST; level++) {
            Set<PieceStore.Key> next = new LinkedHashSet<>();
            for (PieceStore.Key file : files) {
                different.addAll(store.put(List.of(new Piece(level + 1, file.x(), file.z(), halved(store.parts(file))))));
                next.add(new PieceStore.Key(level + 1, file.x() >> 1, file.z() >> 1));
            }
            files = next;
        }
        this.changed.clear();
        return different;
    }

    private @Nullable ByteBuffer halved(@NotNull List<ByteBuffer> parts) {
        char[] colours = new char[Picture.SIZE];
        boolean isEmpty = true;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).hasRemaining()) {
                Picture.halve(parts.get(i), colours, i);
                isEmpty = false;
            }
        }
        return isEmpty ? null : this.picture.write(colours);
    }
}
