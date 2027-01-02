package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BannerPictures;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerFilesTest {

    private static final int LEFT = 5;
    private static final int RIGHT = 15;
    private static final int ROW = 20;

    @TempDir
    private Path folder;
    private Path pack;
    private Path map;

    @BeforeEach
    void open() throws IOException {
        this.pack = this.folder.resolve("pack");
        this.map = this.folder.resolve("map");
        paint("base", 64, 0xffffffff, 0xffffffff);
        // Its left half is clear, and its right half lets half of the cloth through
        paint("half", 64, 0, 0x80ffffff);
        paint("large", 128, 0xff808080, 0);
    }

    private void paint(@NotNull String name, int size, int left, int right) throws IOException {
        BufferedImage picture = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < size * size; i++) {
            picture.setRGB(i % size, i / size, i % size < size * 10 / 64 ? left : right);
        }
        Path file = this.pack.resolve("assets/minecraft/textures/entity/banner/" + name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(picture, "png", file.toFile());
    }

    private @NotNull BannerFiles banners() throws IOException {
        BannerFiles banners = new BannerFiles(this.map);
        try (Assets assets = new Assets(List.of(this.pack), Logger.getLogger("test"))) {
            banners.start(assets);
        }
        return banners;
    }

    private static int dot(byte @NotNull [] all, int banner, int x, int y) {
        int at = banner * BannerPictures.BYTES + (y * BannerPictures.SIZE + x) * 4;
        return (all[at + 3] & 255) << 24 | (all[at] & 255) << 16 | (all[at + 1] & 255) << 8 | all[at + 2] & 255;
    }

    @Test
    void patternsLieAboveEachOtherInTheirColours() throws IOException {
        BannerFiles banners = new BannerFiles(this.map);
        try (Assets assets = new Assets(List.of(this.pack), Logger.getLogger("test"))) {
            banners.start(assets);
            Assertions.assertEquals(0, banners.numberOf("white", "red=half"));
            Assertions.assertEquals(1, banners.numberOf("black", "white=half red=large blue=unknown"));
            Assertions.assertEquals(0, banners.numberOf("white", "red=half"));
            Assertions.assertEquals(2, banners.numberOf("white", "black=half red=half"));
        }
        // The packs are closed by now
        MapFile file = banners.read(List.of(1, 0), banners.version());
        Assertions.assertTrue(file.isFixed());
        Assertions.assertFalse(banners.read(List.of(1, 0), banners.version() + 1).isFixed());
        byte[] all = Pack.unzip(file.packed());
        Assertions.assertEquals(2 * BannerPictures.BYTES, all.length);
        Assertions.assertEquals(0xfff9fffe, dot(all, 1, LEFT, ROW), "the dye of the cloth alone");
        // Half of 0xf9fffe and half of 0xb02e26
        Assertions.assertEquals(0xffd49692, dot(all, 1, RIGHT, ROW));
        Assertions.assertEquals(0xff581713, dot(all, 0, LEFT, ROW), "a larger picture gets the size of the others");
        Assertions.assertEquals(dot(all, 1, 41, 40), dot(all, 1, 47, 47), "its edges go on");
        // Half of 0xb02e26, and a quarter of 0x1d1d21 and of 0xf9fffe
        Assertions.assertEquals(0xff9e5e5a, dot(Pack.unzip(banners.read(List.of(2), banners.version()).packed()), 0, RIGHT, ROW), "the last one lies on top");
        Assertions.assertNull(banners.read(List.of(0, 3), banners.version()), "nobody knows that number");
    }

    @Test
    void thereIsNoFileWithoutADesign() throws IOException {
        BannerFiles banners = banners();
        banners.noteDesigns();
        Assertions.assertTrue(Files.notExists(this.map.resolve("banners.log")));
    }

    @Test
    void manyDesignsTakeLittleRoomAndKeepTheirNumbers() throws IOException {
        List<String> dyes = List.of("red", "green", "blue", "white", "black", "lime", "pink", "gray", "cyan", "brown");
        BannerFiles banners = banners();
        long version = 0;
        for (int i = 0; i < 1000; i++) {
            Assertions.assertEquals(i, banners.numberOf(dyes.get(i / 100), dyes.get(i / 10 % 10) + "=half " + dyes.get(i % 10) + "=stripe_top"));
            if (i % 150 == 149 || i > 995) {
                banners.noteDesigns();
                version = version == 0 ? banners.version() >> 32 : version;
                Assertions.assertEquals(version, banners().version() >> 32);
            }
        }
        banners = banners();
        for (int i = 999; i >= 0; i--) {
            Assertions.assertEquals(i, banners.numberOf(dyes.get(i / 100), dyes.get(i / 10 % 10) + "=half " + dyes.get(i % 10) + "=stripe_top"));
        }
        Assertions.assertTrue(Files.size(this.map.resolve("banners.log")) < 15_000, Files.size(this.map.resolve("banners.log")) + " bytes");
    }

    @Test
    void numbersStayAndOtherPicturesMakeAnotherVersion() throws IOException {
        BannerFiles banners = banners();
        Assertions.assertEquals(0, banners.numberOf("white", "red=half"));
        Assertions.assertEquals(1, banners.numberOf("red", "red=half"));
        banners.noteDesigns();
        banners.numberOf("blue", "red=half");
        banners = banners();
        long version = banners.version();
        Assertions.assertTrue(version > 0 && version < 1L << 53, "browsers know it exactly");
        Assertions.assertEquals(1, banners.numberOf("red", "red=half"));
        Assertions.assertEquals(2, banners.numberOf("green", "red=half"), "nothing uses the one that was not noted");
        Assertions.assertEquals(version, banners().version());
        paint("half", 64, 0xff000000, 0);
        Assertions.assertNotEquals(version, banners().version());
        Files.delete(this.map.resolve("banners.log"));
        paint("half", 64, 0, 0x80ffffff);
        BannerFiles anew = banners();
        anew.numberOf("lime", "red=half");
        anew.noteDesigns();
        Assertions.assertNotEquals(version, banners().version(), "the same numbers stand for other designs now");
    }

    @Test
    void whatWasCutOffIsWrittenAnew() throws IOException {
        BannerFiles banners = banners();
        banners.numberOf("white", "red=half");
        banners.noteDesigns();
        long salt = banners.version() >> 32;
        Path file = this.map.resolve("banners.log");
        long size = Files.size(file);
        banners.numberOf("red", "red=half");
        banners.noteDesigns();
        // In the middle of the second one
        Files.write(file, Arrays.copyOf(Files.readAllBytes(file), (int) size + 20));
        banners = banners();
        Assertions.assertEquals(salt, banners.version() >> 32);
        Assertions.assertEquals(0, banners.numberOf("white", "red=half"));
        Assertions.assertEquals(1, banners.numberOf("blue", "red=half"));
        banners.noteDesigns();
        Assertions.assertEquals(1, banners().numberOf("blue", "red=half"));
        Assertions.assertEquals(salt, banners().version() >> 32);
    }
}
