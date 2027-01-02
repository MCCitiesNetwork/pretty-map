package com.minecraftcitiesnetwork.prettymap.shape;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ItemPicturesTest {

    private static final int SIZE = 32;
    /** As the game holds blocks in an inventory. */
    private static final String HELD = "\"display\": {\"gui\": {\"rotation\": [30, 225, 0], \"scale\": [0.625, 0.625, 0.625]}}";

    @TempDir
    private Path folder;

    @BeforeEach
    void pack() throws IOException {
        write("test/items/block.json", "{\"model\": {\"type\": \"model\", \"model\": \"test:block\"}}");
        write("test/models/block.json", "{" + HELD + """
                , "textures": {"up": "test:red", "side": "test:green"},
                 "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"up": {"texture": "#up"}, "down": {"texture": "#up"},
                  "north": {"texture": "#side"}, "south": {"texture": "#side"}, "west": {"texture": "#side"}, "east": {"texture": "#side"}}}]}""");
        write("test/items/flat.json", """
                {"model": {"type": "model", "model": "test:flat", "tints": [{"type": "dye", "default": -1}]}}""");
        write("test/items/bottle.json", """
                {"model": {"type": "model", "model": "test:flat", "tints": [{"type": "minecraft:potion", "default": -13083194}]}}""");
        write("test/models/flat.json", """
                {"parent": "minecraft:item/generated", "textures": {"layer0": "test:white", "layer1": "test:half"}}""");
        write("minecraft/items/player_head.json", """
                {"model": {"type": "minecraft:special", "base": "minecraft:item/skull", "model": {"type": "minecraft:player_head"}}}""");
        write("minecraft/models/item/skull.json", "{" + HELD.replace("225", "45") + "}");
        write("minecraft/models/item/generated.json", "{\"parent\": \"builtin/generated\", \"gui_light\": \"front\"}");
        write("test/items/odd.json", """
                {"model": {"type": "minecraft:special", "base": "minecraft:item/skull", "model": {"type": "minecraft:shield"}}}""");
        picture("red", 0, 16, 0xffff0000);
        picture("green", 0, 16, 0xff00ff00);
        picture("white", 4, 8, 0xffffffff);
        picture("half", 4, 4, 0x800000ff);
    }

    private void write(String name, String text) throws IOException {
        Path file = this.folder.resolve("assets").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    /** A square in a clear picture. */
    private void picture(String name, int from, int size, int colour) throws IOException {
        Path file = this.folder.resolve("assets/test/textures/" + name + ".png");
        Files.createDirectories(file.getParent());
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < size * size; i++) {
            image.setRGB(from + i % size, from + i / size, colour);
        }
        ImageIO.write(image, "png", file.toFile());
    }

    /** One colour for the front of the head, another for the rest of it, and one for all else. */
    private static byte[] skin(int high, int around) throws IOException {
        BufferedImage image = new BufferedImage(64, high, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < high; y++) {
            for (int x = 0; x < 64; x++) {
                boolean isHead = x < 32 && y < 16;
                image.setRGB(x, y, !isHead ? around : x >= 8 && x < 16 && y >= 8 ? 0xffffff00 : 0xff0000ff);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private int[] draw(String item, int dye, byte[] skin) throws IOException {
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            return new ItemPictures(assets).of(new ItemLook(item, ItemPictures.PLACE, 0, dye), skin, SIZE);
        }
    }

    private static int at(int[] picture, int x, int y) {
        return picture[y * SIZE + x];
    }

    @Test
    void aBlockShowsItsTopAndTwoSidesInTheLightOfAnInventory() throws IOException {
        int[] block = draw("test:block", -1, null);
        Assertions.assertEquals(0, at(block, 0, 0));
        int top = at(block, 16, 9);
        int left = at(block, 11, 20);
        int right = at(block, 21, 20);
        Assertions.assertEquals(0xff, top >>> 24);
        Assertions.assertTrue((top >> 16 & 255) > 240 && (top >> 8 & 255) == 0, "the top is red and bright");
        Assertions.assertEquals(0, left >> 16 & 255);
        Assertions.assertTrue((left >> 8 & 255) > (right >> 8 & 255) + 30, "the left side is lighter than the right one");
    }

    @Test
    void aBottleHasTheColourOfWhatIsInIt() throws IOException {
        Assertions.assertEquals(0xffff2020, at(draw("test:bottle", 0xff2020, null), 20, 20));
        Assertions.assertEquals(0xff385dc6, at(draw("test:bottle", -1, null), 20, 20));
    }

    @Test
    void aFlatItemHasItsDyeAndWhatLiesOnItShinesThrough() throws IOException {
        int[] flat = draw("test:flat", 0x804020, null);
        Assertions.assertEquals(0, at(flat, 4, 4));
        Assertions.assertEquals(0xff804020, at(flat, 20, 20));
        int both = at(flat, 12, 12);
        Assertions.assertEquals(0xff, both >>> 24);
        Assertions.assertEquals(64, both >> 16 & 255, 2);
        Assertions.assertEquals(144, both & 255, 2);
    }

    @Test
    void aHeadLooksOutOfThePictureWithTheSkinOfItsPlayer() throws IOException {
        int[] head = draw(ItemPictures.PLAYER_HEAD, -1, skin(64, 0));
        long face = Arrays.stream(head).filter(dot -> dot >>> 24 == 255 && (dot >> 16 & 255) > 90 && (dot & 255) < 40).count();
        long rest = Arrays.stream(head).filter(dot -> dot >>> 24 == 255 && (dot >> 16 & 255) < 40 && (dot & 255) > 90).count();
        Assertions.assertTrue(face > 30 && rest > face, face + " of the face, " + rest + " of the rest");
    }

    @Test
    void anOldSkinWithoutClearPlacesHasNoHat() throws IOException {
        Assertions.assertArrayEquals(draw(ItemPictures.PLAYER_HEAD, -1, skin(64, 0)), draw(ItemPictures.PLAYER_HEAD, -1, skin(32, 0xff000000)));
    }

    @Test
    void whatIsNoSkinIsRefusedAndWhatIsNotKnownIsNotDrawn() throws IOException {
        BufferedImage huge = new BufferedImage(64, 128, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(huge, "png", out);
        for (byte[] wrong : List.of(new byte[0], new byte[100], out.toByteArray())) {
            Assertions.assertThrows(IOException.class, () -> draw(ItemPictures.PLAYER_HEAD, -1, wrong));
        }
        Assertions.assertNull(draw("test:odd", -1, null));
        Assertions.assertNull(draw("test:nothing", -1, null));
        Assertions.assertNull(draw(ItemPictures.PLAYER_HEAD, -1, null), "there is no usual skin in this pack");
    }
}
