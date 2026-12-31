package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.ClosedFileSystemException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AssetsTest {

    private static final int RED = 0xffff0000;
    private static final int GREEN = 0xff00ff00;
    private static final int BLUE = 0xff0000ff;

    @TempDir
    private Path folder;
    private Path pack;
    private Path game;

    @BeforeEach
    void packs() throws IOException {
        this.pack = this.folder.resolve("pack");
        this.game = this.folder.resolve("game");
        write(this.game.resolve("version.json"), """
                {"pack_version": {"resource_major": 97, "resource_minor": 1}}""");
        picture(this.game.resolve("assets/minecraft/textures/block/wall.png"), RED, GREEN, BLUE, 0x80ff0000);
    }

    private static void write(@NotNull Path file, @NotNull String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private static void picture(@NotNull Path file, int @NotNull ... dots) throws IOException {
        Files.createDirectories(file.getParent());
        BufferedImage image = new BufferedImage(dots.length, 1, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < dots.length; i++) {
            image.setRGB(i, 0, dots[i]);
        }
        ImageIO.write(image, "png", file.toFile());
    }

    private void atlas(@NotNull String sources) throws IOException {
        write(this.pack.resolve("assets/minecraft/atlases/blocks.json"), "{\"sources\": [" + sources + "]}");
    }

    private int @Nullable [] dots(@NotNull String id) throws IOException {
        try (Assets assets = new Assets(List.of(this.pack, this.game), Logger.getLogger("test"))) {
            Picture picture = assets.picture(id);
            if (picture == null) {
                return null;
            }
            int[] dots = new int[picture.wide()];
            for (int i = 0; i < dots.length; i++) {
                float[][] from = picture.dots();
                dots[i] = (int) from[3][i] << 24 | (int) from[0][i] << 16 | (int) from[1][i] << 8 | (int) from[2][i];
            }
            return dots;
        }
    }

    @Test
    void packsThatWereLetGoOfComeBack() throws IOException {
        Path zip = this.folder.resolve("pack.zip");
        try (FileSystem inside = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            write(inside.getPath("assets/test/models/thing.json"), "{\"from\": \"zip\"}");
        }
        Assets assets = new Assets(List.of(zip, this.game), Logger.getLogger("test"));
        JsonObject before = assets.model("test:thing");
        assets.letGo();
        Assertions.assertEquals(before, assets.model("test:thing"));
        Assertions.assertEquals(4, Objects.requireNonNull(assets.picture("block/wall")).wide());
        assets.close();
        // Nobody would close them again
        Assertions.assertThrows(ClosedFileSystemException.class, () -> assets.model("test:other"));
    }

    private @Nullable String model(@NotNull String layers) throws IOException {
        write(this.pack.resolve("pack.mcmeta"), "{\"overlays\": {\"entries\": [" + layers + "]}}");
        for (String layer : List.of("", "a/", "b/")) {
            write(this.pack.resolve(layer + "assets/test/models/thing.json"), "{\"from\": \"" + layer + "\"}");
        }
        try (Assets assets = new Assets(List.of(this.pack, this.game), Logger.getLogger("test"))) {
            return assets.model("test:thing").get("from").getAsString();
        }
    }

    @Test
    void aPictureGetsTheColoursOfAPalette() throws IOException {
        atlas("""
                {"type": "paletted_permutations", "textures": ["block/wall"], "palette_key": "paint:key",
                 "permutations": {"dark": "paint:dark"}}""");
        picture(this.pack.resolve("assets/paint/textures/palettes/key.png"), RED, GREEN);
        picture(this.pack.resolve("assets/paint/textures/palettes/dark.png"), 0xff100000, 0xff001000);

        Assertions.assertArrayEquals(new int[] {0xff100000, 0xff001000, BLUE, 0x80100000}, dots("minecraft:block/wall_dark"));
        Assertions.assertNull(dots("block/wall_light"));
    }

    @Test
    void olderPacksHaveTheirPalettesAmongTheTextures() throws IOException {
        atlas("""
                {"type": "minecraft:paletted_permutations", "textures": ["minecraft:block/wall"], "palette_key": "paint:key",
                 "separator": "-", "permutations": {"dark": "paint:dark"}}""");
        picture(this.pack.resolve("assets/paint/textures/key.png"), GREEN);
        picture(this.pack.resolve("assets/paint/textures/dark.png"), BLUE);

        Assertions.assertArrayEquals(new int[] {RED, BLUE, BLUE, 0x80ff0000}, dots("block/wall-dark"));
    }

    @Test
    void palettesOfDifferentSizeMakeNoPicture() throws IOException {
        atlas("""
                {"type": "paletted_permutations", "textures": ["block/wall"], "palette_key": "paint:key",
                 "permutations": {"dark": "paint:dark"}}""");
        picture(this.pack.resolve("assets/paint/textures/palettes/key.png"), RED, GREEN);
        picture(this.pack.resolve("assets/paint/textures/palettes/dark.png"), BLUE);

        Assertions.assertNull(dots("block/wall_dark"));
    }

    @Test
    void picturesCanHaveAnotherNameThanTheirFile() throws IOException {
        atlas("""
                {"type": "single", "resource": "block/wall", "sprite": "test:other"},
                {"type": "directory", "source": "deep/down", "prefix": "up/"}""");
        picture(this.pack.resolve("assets/test/textures/deep/down/one.png"), BLUE);

        Assertions.assertEquals(RED, dots("test:other")[0]);
        Assertions.assertEquals(BLUE, dots("test:up/one")[0]);
        Assertions.assertNull(dots("test:up/two"));
    }

    @Test
    void aLayerForThisVersionOfTheGameWins() throws IOException {
        Assertions.assertEquals("a/", model("""
                {"formats": [97, 103], "min_format": 97, "max_format": 103, "directory": "a"},
                {"formats": [104, 199], "directory": "b"}"""));
        Assertions.assertEquals("b/", model("""
                {"min_format": 90, "max_format": 97, "directory": "a"}, {"formats": 97, "directory": "b"}"""));
        Assertions.assertEquals("a/", model("""
                {"min_format": [97, 1], "max_format": [97, 1], "directory": "a"},
                {"min_format": [97, 2], "max_format": 98, "directory": "b"}"""));
        Assertions.assertEquals("a/", model("""
                {"formats": {"min_inclusive": 9, "max_inclusive": 97}, "directory": "a"}, {"formats": 96, "directory": "b"}"""));
        Assertions.assertEquals("", model("""
                {"formats": [1, 96], "directory": "a"}"""));
    }

    @Test
    void layersThatCannotBeReadAreLeftOut() throws IOException {
        Assertions.assertEquals("", model("""
                {"formats": "all", "directory": "a"}"""));
    }
}
