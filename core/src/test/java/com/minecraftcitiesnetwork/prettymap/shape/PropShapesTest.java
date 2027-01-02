package com.minecraftcitiesnetwork.prettymap.shape;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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

class PropShapesTest {

    private static final int HEAD = 16;

    @TempDir
    private Path folder;

    @BeforeEach
    void pack() throws IOException {
        write("items/chair.json", """
                {"model": {"type": "condition", "property": "has_component", "component": "dyed_color",
                 "on_true": {"type": "model", "model": "test:chair", "tints": [{"type": "dye", "default": -1}]},
                 "on_false": {"type": "model", "model": "test:plain"}}}""");
        write("items/leaf.json", """
                {"model": {"type": "minecraft:model", "model": "test:leaf"}}""");
        write("models/plain.json", """
                {"textures": {"0": "test:wood"},
                 "display": {"fixed": {"scale": [2, 2, 2], "translation": [0, 8, 0]}},
                 "elements": [{"from": [0, 0, 0], "to": [16, 16, 4],
                  "faces": {"north": {"texture": "#0", "uv": [0, 0, 16, 16], "tintindex": 0}}}]}""");
        write("models/chair.json", """
                {"parent": "test:plain"}""");
        write("models/leaf.json", """
                {"parent": "minecraft:item/generated", "textures": {"layer0": "test:tiny"}}""");
        picture("wood", 32, 64);
        picture("tiny", 4, 4);
    }

    private void write(@NotNull String name, @NotNull String text) throws IOException {
        Path file = this.folder.resolve("assets/test").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void picture(@NotNull String name, int wide, int high) throws IOException {
        Path file = this.folder.resolve("assets/test/textures/" + name + ".png");
        Files.createDirectories(file.getParent());
        BufferedImage image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < wide * high; i++) {
            image.setRGB(i % wide, i / wide, 0xff804020);
        }
        ImageIO.write(image, "png", file.toFile());
    }

    private @NotNull ByteBuffer content(@NotNull ItemLook @NotNull ... looks) throws IOException {
        PropShapes shapes = new PropShapes(List.of());
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            shapes.use(assets);
            for (ItemLook look : looks) {
                shapes.numberOf(look.toString());
            }
            return ByteBuffer.wrap(shapes.content()).order(ByteOrder.LITTLE_ENDIAN);
        }
    }

    @Test
    void aFaceShowsItsBackToWhereItLooks() throws IOException {
        ByteBuffer out = content(new ItemLook("test:chair", "none", 0, -1));
        Assertions.assertEquals(1, out.getInt(0));
        Assertions.assertEquals(1, out.getInt(4));
        int corner = HEAD + 16;
        // The north face, half a block from the middle, is in the south now
        for (int i = 0; i < 4; i++) {
            Assertions.assertEquals(2048, out.getShort(corner + i * 16 + 4));
        }
        Assertions.assertArrayEquals(new byte[] {0, 0, 127},
                new byte[] {out.get(corner + 6), out.get(corner + 7), out.get(corner + 8)});
        Assertions.assertArrayEquals(new byte[] {-1, -1, -1},
                new byte[] {out.get(corner + 9), out.get(corner + 10), out.get(corner + 11)});
    }

    @Test
    void theWayItIsHeldAndItsDyeCount() throws IOException {
        ByteBuffer out = content(new ItemLook("test:chair", "FIXED", 0, 0x102030));
        int corner = HEAD + 16;
        Assertions.assertEquals(4096, out.getShort(corner + 4));
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            lowest = Math.min(lowest, out.getShort(corner + i * 16 + 2));
        }
        Assertions.assertEquals(-2048, lowest, "twice as large, and half a block up");
        Assertions.assertArrayEquals(new byte[] {0x10, 0x20, 0x30},
                new byte[] {out.get(corner + 9), out.get(corner + 10), out.get(corner + 11)});
    }

    @Test
    void theLeftHandIsTheMirroredRightOne() throws IOException {
        write("models/leaf.json", """
                {"parent": "minecraft:item/generated", "textures": {"layer0": "test:tiny"}, "display": {
                 "thirdperson_righthand": {"rotation": [0, 90, 0], "translation": [8, 0, 0]},
                 "firstperson_lefthand": {"translation": [8, 4, 0]}}}""");
        List<Integer> right = reach(content(new ItemLook("test:leaf", "thirdperson_righthand", 0, -1)), 2);
        List<Integer> left = reach(content(new ItemLook("test:leaf", "thirdperson_lefthand", 0, -1)), 2);
        Assertions.assertEquals(-2048, (right.get(0) + right.get(3)) / 2);
        Assertions.assertEquals(2048, (left.get(0) + left.get(3)) / 2, "as the right one where the model says nothing of it");
        List<Integer> own = reach(content(new ItemLook("test:leaf", "firstperson_lefthand", 0, -1)), 2);
        Assertions.assertEquals(2048, (own.get(0) + own.get(3)) / 2, "also mirrored where it does");
        Assertions.assertEquals(1024, (own.get(1) + own.get(4)) / 2);
    }

    /** Of all corners of a model the least and the most, in 4096ths of a block: x, y and z. */
    private static @NotNull List<Integer> reach(@NotNull ByteBuffer out, int faces) {
        int[] all = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int i = 0; i < faces * 12; i++) {
            int place = out.getShort(HEAD + 16 + i / 3 * 16 + i % 3 * 2);
            all[i % 3] = Math.min(all[i % 3], place);
            all[3 + i % 3] = Math.max(all[3 + i % 3], place);
        }
        return Arrays.stream(all).boxed().toList();
    }

    @Test
    void aBlockStandsAsItsStateSays() throws IOException {
        write("blockstates/stool.json", """
                {"variants": {"facing=north": {"model": "test:plain"}, "facing=east": {"model": "test:plain", "y": 90}}}""");
        ByteBuffer north = content(ItemLook.block("test:stool[facing=north]"));
        Assertions.assertEquals(1, north.getInt(4));
        Assertions.assertEquals(List.of(-2048, -2048, -2048, 2048, 2048, -2048), reach(north, 1), "blocks are not turned around as items are");
        Assertions.assertEquals(List.of(2048, -2048, -2048, 2048, 2048, 2048), reach(content(ItemLook.block("test:stool[facing=east]")), 1));
        Assertions.assertEquals(0, content(ItemLook.block("test:nothing")).getInt(4));
    }

    @Test
    void aPaintingIsAsLargeAsItSaysAndLooksNorth() throws IOException {
        picture("painting/city", 64, 32);
        ByteBuffer out = content(ItemLook.painting("test:city", 4, 2));
        Assertions.assertEquals(1, out.getInt(4), "without the wood of the game there is only the picture");
        Assertions.assertEquals(List.of(-8192, -4096, -128, 8192, 4096, -128), reach(out, 1));
        Assertions.assertArrayEquals(new byte[] {0, 0, -127}, new byte[] {out.get(HEAD + 16 + 6), out.get(HEAD + 16 + 7), out.get(HEAD + 16 + 8)});
        picture("../../minecraft/textures/painting/back", 16, 16);
        out = content(ItemLook.painting("test:city", 4, 2));
        Assertions.assertEquals(6, out.getInt(4), "with it, wood is all around and behind");
        Assertions.assertEquals(List.of(-8192, -4096, -128, 8192, 4096, 128), reach(out, 6));
    }

    @Test
    void flatItemsHaveTwoSidesAndUnknownOnesNone() throws IOException {
        ByteBuffer out = content(new ItemLook("test:leaf", "none", 0, -1), new ItemLook("test:none", "none", 0, -1));
        Assertions.assertEquals(2, out.getInt(0));
        Assertions.assertEquals(2, out.getInt(4));
        Assertions.assertEquals(2, out.getInt(HEAD + 4));
        Assertions.assertEquals(0, out.getInt(HEAD + 12 + 4));
    }

    @Test
    void picturesStayApart() throws IOException {
        ByteBuffer out = content(new ItemLook("test:chair", "none", 0, -1), new ItemLook("test:leaf", "none", 0, -1));
        int wide = out.getInt(8);
        int high = out.getInt(12);
        Assertions.assertEquals(128, wide);
        Assertions.assertEquals(64, high);
        Assertions.assertEquals(out.capacity(), HEAD + 32 + 3 * 64 + wide * high * 4);
        int picture = out.capacity() - wide * high * 4;
        Assertions.assertEquals((byte) 0x80, out.get(picture));
        Assertions.assertEquals(-1, out.get(picture + 3));
        // Beside the tall one its square is empty, but has its colour
        Assertions.assertEquals((byte) 0x80, out.get(picture + 40 * 4));
        Assertions.assertEquals(0, out.get(picture + 40 * 4 + 3));
        Assertions.assertEquals(-1, out.get(picture + 70 * 4 + 3));
    }
}
