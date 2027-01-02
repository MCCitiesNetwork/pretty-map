package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FarPicturesTest {

    private static final char GREY = 1 + (12 << 10 | 12 << 5 | 12);
    private static final char RED = 1 + (28 << 10);

    @TempDir
    private Path folder;
    private final FarPictures pictures = new FarPictures();

    private static @NotNull Piece patch(int x, int z, char colour) {
        char[] colours = new char[Picture.SIZE];
        Arrays.fill(colours, colour);
        return new Piece(Picture.FIRST, x, z, new Picture().write(colours));
    }

    private static int colour(@NotNull PieceStore store, int level, int x, int z, int part, int spot) throws IOException {
        ByteBuffer picture = store.parts(new PieceStore.Key(level, x, z)).get(part);
        int count = picture.get(0) & 255 | (picture.get(1) & 255) << 8;
        int place = picture.get(2 + 2 * count + spot) & 255;
        return picture.get(2 + place) & 255 | (picture.get(2 + count + place) & 255) << 8;
    }

    @Test
    void eachPatchLiesAtItsPlaceInAllOfThem() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        // The south-eastern part of the file at -1, 0, and that is the north-eastern part of the next one
        this.pictures.note(store.put(List.of(patch(-1, 1, RED), patch(-2, 0, GREY))));
        Assertions.assertTrue(this.pictures.isChanged());
        Assertions.assertEquals(Set.of(new PieceStore.Key(9, -1, 0), new PieceStore.Key(10, -1, 0),
                new PieceStore.Key(11, -1, 0)), Set.copyOf(this.pictures.draw(store)));
        Assertions.assertFalse(this.pictures.isChanged());
        Assertions.assertEquals(GREY, colour(store, 9, -1, 0, 1, 0));
        Assertions.assertEquals(RED, colour(store, 9, -1, 0, 1, Picture.SIZE - 1));
        Assertions.assertEquals(0, colour(store, 9, -1, 0, 1, Picture.WIDE - 1), "no patch there");
        Assertions.assertEquals(RED, colour(store, 10, -1, 0, 1, 63 * Picture.WIDE + 127));
        Assertions.assertEquals(RED, colour(store, 11, -1, 0, 1, 31 * Picture.WIDE + 127));
    }

    @Test
    void theOthersInTheSameFileStay() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        this.pictures.note(store.put(List.of(patch(0, 0, RED))));
        this.pictures.draw(store);
        this.pictures.note(store.put(List.of(patch(2, 0, GREY))));
        this.pictures.draw(store);
        Assertions.assertEquals(RED, colour(store, 10, 0, 0, 0, 0));
        Assertions.assertEquals(GREY, colour(store, 10, 0, 0, 0, 64));
    }

    @Test
    void whatIsGoneIsGoneFromAllOfThem() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        this.pictures.note(store.put(List.of(patch(0, 0, RED))));
        this.pictures.draw(store);
        this.pictures.note(store.put(List.of(new Piece(Picture.FIRST, 0, 0, null))));
        this.pictures.draw(store);
        for (int level = Picture.FIRST; level <= Picture.LAST; level++) {
            Assertions.assertTrue(store.filesOf(level).isEmpty(), "level " + level);
        }
    }

    /** The server was killed after only some of them had been written. */
    @Test
    void theyCatchUpEvenWhenTheFirstOnesAreRight() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(List.of(patch(0, 0, RED)));
        this.pictures.touch(0, 0);
        this.pictures.draw(store);
        store.put(List.of(new Piece(Picture.LAST, 0, 0, null)));
        this.pictures.touch(0, 0);
        Assertions.assertEquals(List.of(new PieceStore.Key(Picture.LAST, 0, 0)), this.pictures.draw(store));
    }
}
