package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The pictures on blocks: as sharp as in the game, and painted like there. */
class BlockPicturesTest {

    private static final int EMPTY = 0;
    private static final int GREY = 0xff808080;
    private static final int UP = 3;
    private static final String WHOLE_TOP = """
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {"up": {"texture": "#a", "tintindex": 0}}}""";

    @TempDir
    Path folder;
    private ShownBlocks blocks;

    @BeforeEach
    void pack() {
        this.blocks = new ShownBlocks(this.folder);
    }

    /** Every dot has another colour. */
    private static int dot(int x, int y) {
        return 0xff000000 | x * 5 << 16 | y * 5 << 8 | 77;
    }

    private static @NotNull String board(double wide, double high, @NotNull String uv) {
        return "{\"from\":[0,0,7],\"to\":[" + wide + "," + high + ",9],\"faces\":{\"south\":{\"texture\":\"#a\",\"uv\":" + uv + "}}}";
    }

    private @NotNull BlockShapes painted(@NotNull String block) throws IOException {
        this.blocks.block(block, WHOLE_TOP);
        this.blocks.picture(block, 16, 16, (x, y) -> 0xffffffff);
        return this.blocks.shapes();
    }

    private static int top(@NotNull BlockShapes shapes, @NotNull String state) {
        ShownBlocks.Shown face = ShownBlocks.faces(shapes, state).getFirst();
        Assertions.assertEquals(0, face.tint(), "painted by the plugin, and not by the page as well");
        return face.colourAt(.5, .5);
    }

    @Test
    void shrunkPicturesWithHolesAreNoGlass() throws IOException {
        this.blocks.block("sieve", WHOLE_TOP);
        this.blocks.picture("sieve", 32, 32, (x, y) -> x % 5 < 2 ? EMPTY : GREY);
        BlockShapes shapes = this.blocks.shapes();
        Assertions.assertFalse(ShownBlocks.faces(shapes, "sieve").getFirst().clear());
        byte[] dots = shapes.textures();
        for (int i = 3; i < dots.length; i += 4) {
            Assertions.assertTrue(dots[i] == 0 || dots[i] == -1, "a dot is there or it is not");
        }
    }

    @Test
    void shrunkGlassStaysGlass() throws IOException {
        this.blocks.block("pane", WHOLE_TOP);
        this.blocks.picture("pane", 32, 32, (x, y) -> 0x80808080);
        Assertions.assertTrue(ShownBlocks.faces(this.blocks.shapes(), "pane").getFirst().clear());
    }

    @Test
    void partsOfLargePicturesKeepTheirDots() throws IOException {
        this.blocks.block("board", board(14, 10, "[1,2,8,7]"));
        this.blocks.picture("board", 32, 32, BlockPicturesTest::dot);
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(this.blocks.shapes(), "board");
        Assertions.assertEquals(1, faces.size());
        for (int x = 0; x < 14; x++) {
            for (int y = 0; y < 10; y++) {
                Assertions.assertEquals(dot(2 + x, 4 + y), faces.getFirst().colourAt((x + .5) / 14, 1 - (y + .5) / 10));
            }
        }
    }

    @Test
    void longPartsAreCutInTwo() throws IOException {
        this.blocks.block("board", board(16, 8, "[2,1,14,7]"));
        this.blocks.picture("board", 32, 32, BlockPicturesTest::dot);
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(this.blocks.shapes(), "board");
        Assertions.assertEquals(2, faces.size());
        ShownBlocks.Shown left = faces.getFirst();
        ShownBlocks.Shown right = faces.getLast();
        Assertions.assertEquals(left.end(0, true), right.end(0, false), .02, "without a gap");
        Assertions.assertEquals(16, right.end(0, true), .02);
        for (int x = 0; x < 24; x++) {
            int is = x < 16 ? left.colourAt((x + .5) / 16, .99) : right.colourAt((x - 16 + .5) / 8, .99);
            Assertions.assertEquals(dot(4 + x, 2), is);
        }
    }

    @Test
    void equalPartsAreKeptOnceAndSmallOnesShareALayer() throws IOException {
        this.blocks.block("board", board(14, 5, "[0,0,7,2.5]") + "," + board(14, 5, "[8,8,15,10.5]")
                + "," + board(14, 6, "[0,4,7,7]"));
        this.blocks.picture("board", 32, 32, (x, y) -> dot(x % 16, y % 16));
        BlockShapes shapes = this.blocks.shapes();
        int before = shapes.textures().length;
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(shapes, "board");
        Assertions.assertEquals(faces.get(0).colourAt(0, .99), faces.get(1).colourAt(0, .99));
        Assertions.assertEquals(before + Texture.BYTES, shapes.textures().length);
    }

    @Test
    void picturesOfWholeBlocksAreShrunkHoweverLittleIsShown() throws IOException {
        // A slab in a pack with 32 dots for each block
        this.blocks.block("slab", board(16, 8, "[0,8,16,16]") + "," + board(8, 8, "[0,8,8,16]"));
        this.blocks.picture("slab", 32, 32, BlockPicturesTest::dot);
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(this.blocks.shapes(), "slab");
        Assertions.assertEquals(2, faces.size());
        Assertions.assertEquals(faces.get(0).layer(), faces.get(1).layer());
    }

    @Test
    void onlyThePlantsOfTheGameArePainted() throws IOException {
        Assertions.assertEquals(0xffffffff, top(painted("cherry_leaves"), "cherry_leaves"));
        Assertions.assertEquals(0xffffffff, top(painted("lava_cauldron"), "lava_cauldron"));
        Assertions.assertEquals(0xffffffff, top(painted("stonecutter"), "stonecutter"));
        Assertions.assertEquals(0xffa37546, top(painted("leaf_litter"), "leaf_litter"));
        for (String green : List.of("oak_leaves", "vine", "short_grass", "sugar_cane", "birch_leaves", "lily_pad")) {
            Assertions.assertNotEquals(0, ShownBlocks.faces(painted(green), green).getFirst().tint(), green);
        }
    }

    @Test
    void petalsArePaintedOnlyOnTheirStems() throws IOException {
        this.blocks.block("pink_petals", WHOLE_TOP + "," + WHOLE_TOP.replace("\"tintindex\": 0", "\"tintindex\": 1"));
        this.blocks.picture("pink_petals", 16, 16, (x, y) -> 0xffffffff);
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(this.blocks.shapes(), "pink_petals");
        Assertions.assertEquals(0, faces.get(0).tint());
        Assertions.assertNotEquals(0, faces.get(1).tint());
    }

    @Test
    void redstoneShinesWithItsPowerAndStemsRipen() throws IOException {
        BlockShapes wire = painted("redstone_wire");
        Assertions.assertEquals(0xff4c0000, top(wire, "redstone_wire[power=0]"));
        Assertions.assertEquals(0xffff3200, top(wire, "redstone_wire[power=15]"));
        BlockShapes stem = painted("melon_stem");
        Assertions.assertEquals(0xff00ff00, top(stem, "melon_stem[age=0]"));
        Assertions.assertEquals(0xffe0c71c, top(stem, "melon_stem[age=7]"));
        Assertions.assertEquals(0xffe0c71c, top(painted("attached_melon_stem"), "attached_melon_stem"));
    }

    @Test
    void plantsAreLitFromAbove() throws IOException {
        for (String saysSo : List.of("\"shade_direction_override\": \"up\"", "\"shade\": false")) {
            this.blocks.block("fern", """
                    {"from": [0, 0, 8], "to": [16, 16, 8], %s, "faces": {"south": {"texture": "#a"}}}""".formatted(saysSo));
            this.blocks.picture("fern", 16, 16, (x, y) -> GREY);
            ShownBlocks.Shown face = ShownBlocks.faces(this.blocks.shapes(), "fern").getFirst();
            Assertions.assertEquals(UP, face.shading());
            Assertions.assertEquals(5, face.side(), "it still looks south");
        }
    }
}
