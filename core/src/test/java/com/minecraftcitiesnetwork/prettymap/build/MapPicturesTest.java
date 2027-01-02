package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.SavedMap;
import com.minecraftcitiesnetwork.prettymap.shape.MapColours;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MapPicturesTest {

    private static final int MINUTE = 60_000;

    @TempDir
    private Path folder;
    private Path files;
    private MapPictures pictures;
    private long clock;

    @BeforeEach
    void open() throws IOException {
        this.files = this.folder.resolve("maps");
        this.pictures = open(100);
    }

    private MapPictures open(int most) throws IOException {
        return new MapPictures(this.folder, this.files, most, Logger.getLogger("test"));
    }

    /** Some picture, another one for each number. */
    static byte[] painted(int number) {
        byte[] colours = new byte[SavedMap.DOTS];
        for (int i = 0; i < colours.length; i++) {
            colours[i] = (byte) (4 + (i / 128 / 8 * number + i % 128 / 8) % 244);
        }
        return colours;
    }

    /** Writes a map as the server does. @param at when that was, in milliseconds */
    static void save(@NotNull Path folder, int map, byte @NotNull [] colours, long at) throws IOException {
        Files.createDirectories(folder);
        Path file = SavedMap.file(folder, map);
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(5000);
            out.writeByte(10);
            out.writeUTF("data");
            out.writeByte(8);
            out.writeUTF("dimension");
            out.writeUTF("minecraft:overworld");
            out.writeByte(9);
            out.writeUTF("banners");
            out.writeByte(0);
            out.writeInt(0);
            out.writeByte(7);
            out.writeUTF("colors");
            out.writeInt(colours.length);
            out.write(colours);
            out.writeByte(1);
            out.writeUTF("locked");
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        Files.setLastModifiedTime(file, FileTime.fromMillis(at));
    }

    /** What the next look brings. */
    private void look(@NotNull Integer... inFrames) {
        this.clock += MINUTE;
        while (this.pictures.goOn(this.clock, List.of(inFrames))) {
            Assertions.assertFalse(this.pictures.isDue(this.clock));
        }
    }

    private byte[] shown(int map) throws IOException {
        long picture = this.pictures.pictureOf(map);
        return picture == 0 ? null : of(picture);
    }

    private byte[] of(long picture) throws IOException {
        byte[] file = Pack.unzip(this.pictures.read(List.of(picture)).packed());
        Assertions.assertArrayEquals(MapColours.all(), Arrays.copyOf(file, MapColours.BYTES));
        return Arrays.copyOfRange(file, MapColours.BYTES, file.length);
    }

    @Test
    void theFileOfAMapSaysWhatItShows() throws IOException {
        save(this.files, 3, painted(1), 1000);
        this.pictures.need(3);
        Assertions.assertArrayEquals(painted(1), shown(3));
        this.pictures.need(4);
        Assertions.assertEquals(0, this.pictures.pictureOf(4), "there is no such file");
    }

    @Test
    void theSamePictureIsThereOnlyOnce() throws IOException {
        for (int map = 0; map < 50; map++) {
            save(this.files, map, painted(1), 1000);
            this.pictures.need(map);
            Assertions.assertEquals(this.pictures.pictureOf(0), this.pictures.pictureOf(map));
        }
        Assertions.assertTrue(Files.size(this.folder.resolve("maps.log")) < 50 * 32 + 1000);
    }

    @Test
    void whatIsPaintedAnewGetsAnotherName() throws IOException {
        save(this.files, 3, painted(1), 1000);
        look(3);
        long before = this.pictures.pictureOf(3);
        int news = this.pictures.news();
        look(3);
        Assertions.assertEquals(news, this.pictures.news());
        save(this.files, 3, painted(2), 2000);
        look(3);
        Assertions.assertNotEquals(news, this.pictures.news());
        Assertions.assertNotEquals(before, this.pictures.pictureOf(3));
        Assertions.assertArrayEquals(painted(2), shown(3));
        Assertions.assertArrayEquals(painted(1), of(before), "pages may still ask for it");
        for (int i = 0; i < 12; i++) {
            look(3);
        }
        Assertions.assertNull(this.pictures.read(List.of(before)), "and nobody does after a while");
        Assertions.assertArrayEquals(painted(2), shown(3));
        save(this.files, 3, painted(1), 500);
        look(3);
        Assertions.assertArrayEquals(painted(1), shown(3), "also from a backup");
        Assertions.assertEquals(before, this.pictures.pictureOf(3), "and the same picture always has the same name");
    }

    @Test
    void whatTheServerTellsCountsUntilANewerFileComes() throws IOException {
        save(this.files, 3, painted(1), 1000);
        look(3);
        this.pictures.hear(Map.of(3, new LiveChunks.Painted(painted(2), 5000)));
        look(3);
        Assertions.assertArrayEquals(painted(2), shown(3), "the file is older");
        this.pictures = open(100);
        look(3);
        Assertions.assertArrayEquals(painted(2), shown(3), "also after a start");
        save(this.files, 3, painted(3), 6000);
        look(3);
        Assertions.assertArrayEquals(painted(3), shown(3));
    }

    @Test
    void whatNoFrameHasAnyMoreGoes() throws IOException {
        save(this.files, 3, painted(1), 1000);
        save(this.files, 4, painted(2), 1000);
        look(3, 4);
        long gone = this.pictures.pictureOf(4);
        look(3);
        Assertions.assertNotEquals(0, this.pictures.pictureOf(4), "it may only be on its way to another frame");
        for (int i = 0; i < 12; i++) {
            look(3);
        }
        Assertions.assertEquals(0, this.pictures.pictureOf(4));
        Assertions.assertNull(this.pictures.read(List.of(gone)));
        Assertions.assertArrayEquals(painted(1), shown(3));
        this.pictures = open(100);
        Assertions.assertNull(this.pictures.read(List.of(gone)));
        Assertions.assertArrayEquals(painted(1), shown(3));
    }

    @Test
    void emptyMapsHaveNoPicture() throws IOException {
        byte[] empty = new byte[SavedMap.DOTS];
        Arrays.fill(empty, 0, 500, (byte) 3);
        save(this.files, 3, empty, 1000);
        look(3);
        Assertions.assertEquals(0, this.pictures.pictureOf(3));
        empty[77] = (byte) 200;
        save(this.files, 3, empty, 2000);
        look(3);
        Assertions.assertArrayEquals(empty, shown(3));
    }

    @Test
    void damagedFilesAreLookedAtAgain() throws IOException {
        save(this.files, 3, painted(1), 1000);
        look(3);
        byte[] whole = Files.readAllBytes(SavedMap.file(this.files, 3));
        Files.write(SavedMap.file(this.files, 3), Arrays.copyOf(whole, whole.length / 2));
        Files.setLastModifiedTime(SavedMap.file(this.files, 3), FileTime.fromMillis(2000));
        look(3);
        Assertions.assertArrayEquals(painted(1), shown(3), "it stays as it was");
        save(this.files, 3, painted(2), 2000);
        look(3);
        Assertions.assertArrayEquals(painted(2), shown(3));
        save(this.files, 5, new byte[100], 1000);
        look(3, 5);
        Assertions.assertEquals(0, this.pictures.pictureOf(5));
    }

    @Test
    void furtherOnesWaitForRoom() throws IOException {
        this.pictures = open(2);
        for (int map = 1; map <= 3; map++) {
            save(this.files, map, painted(map), 1000);
            this.pictures.need(map);
        }
        Assertions.assertArrayEquals(painted(2), shown(2));
        Assertions.assertNull(shown(3));
        for (int i = 0; i < 13; i++) {
            look(2, 3);
        }
        Assertions.assertArrayEquals(painted(3), shown(3));
        Assertions.assertNull(shown(1));
    }

    @Test
    void nothingStaysWhenNobodyWantsThem() throws IOException {
        save(this.files, 3, painted(1), 1000);
        look(3);
        Assertions.assertTrue(this.pictures.goOn(this.clock, null));
        Assertions.assertEquals(0, Files.size(this.folder.resolve("maps.log")));
        Assertions.assertFalse(this.pictures.goOn(this.clock, null), "only once");
        Assertions.assertEquals(0, this.pictures.pictureOf(3));
        look(3);
        Assertions.assertArrayEquals(painted(1), shown(3));
        this.pictures = open(100);
        Assertions.assertArrayEquals(painted(1), shown(3));
    }

    @Test
    void nobodyCanTellTheNameFromThePicture() throws IOException {
        save(this.files, 3, painted(1), 1000);
        look(3);
        MapPictures other = new MapPictures(this.folder.resolve("other"), this.files, Logger.getLogger("test"));
        other.need(3);
        Assertions.assertNotEquals(this.pictures.pictureOf(3), other.pictureOf(3));
        Assertions.assertNull(this.pictures.read(List.of(this.pictures.pictureOf(3), 12345L)), "one of them is not known");
        Assertions.assertNull(this.pictures.read(List.of(3L << 32)), "the number of a map is no name");
    }

    @Test
    void coloursAreThoseOfTheGame() {
        byte[] all = MapColours.all();
        Assertions.assertEquals(List.of("00000000", "00000000", "597d27ff", "6d9930ff", "7fb238ff", "435e1dff", "7fa796ff", "00000000"),
                List.of(0, 3, 4, 5, 6, 7, 246, 248).stream().map(number -> String.format("%02x%02x%02x%02x", all[number * 4], all[number * 4 + 1], all[number * 4 + 2], all[number * 4 + 3])).toList());
    }
}
