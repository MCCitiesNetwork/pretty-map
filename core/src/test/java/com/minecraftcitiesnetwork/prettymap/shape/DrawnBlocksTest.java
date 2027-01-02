package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Blocks that the game draws by code: their files say nothing but the picture of their splinters. */
class DrawnBlocksTest {

    private static final int X = 0;
    private static final int Y = 1;
    private static final int Z = 2;
    private static final int WEST = 0;
    private static final int EAST = 1;
    private static final int SOUTH = 5;
    private static final double CLOSE = .03;

    @TempDir
    Path folder;
    private ShownBlocks blocks;

    @BeforeEach
    void pack() {
        this.blocks = new ShownBlocks(this.folder);
    }

    private @NotNull BlockShapes shapes(@NotNull String block, @NotNull String picture, int wide, int high) throws IOException {
        this.blocks.write("blockstates/" + block + ".json", "{\"variants\":{\"\":{\"model\":\"nothing\"}}}");
        this.blocks.write("models/nothing.json", "{\"textures\":{\"particle\":\"planks\"}}");
        this.blocks.picture("planks", 16, 16, (x, y) -> 0xffff00ff);
        // Red says how far to the right a dot is, green how far down
        this.blocks.picture("entity/" + picture, wide, high, (x, y) -> 0xff000000 | x * 3 << 16 | y * 3 << 8 | 255);
        return this.blocks.shapes();
    }

    private static void assertReaches(@NotNull List<ShownBlocks.Shown> faces, int axis, double from, double to) {
        Assertions.assertEquals(from, ShownBlocks.lowest(faces, axis), CLOSE);
        Assertions.assertEquals(to, ShownBlocks.highest(faces, axis), CLOSE);
    }

    @Test
    void chestsHaveALockWhereTheyLook() throws IOException {
        BlockShapes shapes = shapes("chest", "chest/normal", 64, 64);
        List<ShownBlocks.Shown> south = ShownBlocks.faces(shapes, "chest[facing=south,type=single]");
        assertReaches(south, X, 1, 15);
        assertReaches(south, Y, 0, 14);
        assertReaches(south, Z, 1, 16);
        assertReaches(ShownBlocks.faces(shapes, "chest[facing=north,type=single]"), Z, 0, 15);
        assertReaches(ShownBlocks.faces(shapes, "chest[facing=west,type=single]"), X, 0, 15);
        assertReaches(ShownBlocks.faces(shapes, "chest[facing=east,type=single]"), X, 1, 16);
    }

    @Test
    void halvesOfChestsMeetWithoutAWall() throws IOException {
        shapes("chest", "chest/normal_left", 64, 64);
        BlockShapes shapes = shapes("chest", "chest/normal_right", 64, 64);
        List<ShownBlocks.Shown> left = ShownBlocks.faces(shapes, "chest[facing=south,type=left]");
        List<ShownBlocks.Shown> right = ShownBlocks.faces(shapes, "chest[facing=south,type=right]");
        assertReaches(left, X, 0, 15);
        assertReaches(right, X, 1, 16);
        Assertions.assertTrue(left.stream().noneMatch(face -> face.side() == WEST));
        Assertions.assertTrue(right.stream().noneMatch(face -> face.side() == EAST));
    }

    @Test
    void skullsTurnAndHangOnWalls() throws IOException {
        BlockShapes ground = shapes("skeleton_skull", "skeleton/skeleton", 64, 32);
        List<ShownBlocks.Shown> standing = ShownBlocks.faces(ground, "skeleton_skull[rotation=8]");
        assertReaches(standing, X, 4, 12);
        assertReaches(standing, Y, 0, 8);
        // The eyes are in the part of the picture that begins at 8, 8
        ShownBlocks.Shown face = standing.stream().filter(one -> one.side() == SOUTH).findFirst().orElseThrow();
        Assertions.assertEquals(0xff000000 | 8 * 3 << 16 | 8 * 3 << 8 | 255, face.colourNear(4.1, 7.9, 12));
        assertReaches(ShownBlocks.faces(ground, "skeleton_skull[rotation=2]"), X, 8 - 4 * Math.sqrt(2), 8 + 4 * Math.sqrt(2));
        List<ShownBlocks.Shown> hanging = ShownBlocks.faces(shapes("skeleton_wall_skull", "skeleton/skeleton", 64, 32),
                "skeleton_wall_skull[facing=south]");
        assertReaches(hanging, Y, 4, 12);
        assertReaches(hanging, Z, 0, 8);
        ShownBlocks.Shown front = hanging.stream().filter(one -> one.side() == SOUTH).findFirst().orElseThrow();
        Assertions.assertEquals(face.colourNear(4.1, 7.9, 12), front.colourNear(4.1, 11.9, 8), "it looks away from the wall");
    }

    @Test
    void bannersShowTheirColourAndArePlainFromAfar() throws IOException {
        this.blocks.picture("entity/banner/base", 64, 64, (x, y) -> 0xffffffff);
        BlockShapes standing = shapes("red_banner", "banner/banner_base", 64, 64);
        List<ShownBlocks.Shown> faces = ShownBlocks.faces(standing, "red_banner[rotation=0]");
        assertReaches(faces, Y, 0, 44 * 2 / 3.);
        Assertions.assertTrue(faces.stream().anyMatch(face -> face.colourAt(.5, .5) == 0xffb02e26));
        Assertions.assertEquals(0, standing.fill(standing.numberOf("minecraft:red_banner[rotation=0]")));
        List<ShownBlocks.Shown> hanging = ShownBlocks.faces(shapes("red_wall_banner", "banner/banner_base", 64, 64),
                "red_wall_banner[facing=south]");
        Assertions.assertTrue(ShownBlocks.highest(hanging, Z) < 4, "close to the wall");
        Assertions.assertTrue(ShownBlocks.lowest(hanging, Y) < -12, "down over the block below");
    }

    @Test
    void shulkerBoxesOpenWhereTheyLook() throws IOException {
        BlockShapes shapes = shapes("red_shulker_box", "shulker/shulker_red", 64, 64);
        int upright = shapes.numberOf("minecraft:red_shulker_box[facing=up]");
        Assertions.assertTrue(shapes.isSolid(upright));
        int lid = 0xff000000 | 16 * 3 << 16 | 255;
        for (String facing : List.of("west", "east", "down", "up", "north", "south")) {
            List<ShownBlocks.Shown> faces = ShownBlocks.faces(shapes, "red_shulker_box[facing=" + facing + "]");
            int side = List.of(ModelReader.SIDES).indexOf(facing);
            for (int axis = 0; axis < 3; axis++) {
                assertReaches(faces, axis, 0, 16);
            }
            Assertions.assertTrue(faces.stream().filter(face -> face.side() == side).anyMatch(face ->
                    List.of(face.colourAt(.01, .99), face.colourAt(.01, .01), face.colourAt(.99, .99),
                            face.colourAt(.99, .01)).contains(lid)), "the lid looks " + facing);
        }
    }

    @Test
    void bellsAndPotsAndBooksAreThere() throws IOException {
        assertReaches(ShownBlocks.faces(shapes("bell", "bell/bell_body", 32, 32), "bell"), Y, 4, 13);
        this.blocks.picture("entity/decorated_pot/decorated_pot_side", 16, 16, (x, y) -> 0xff808080);
        assertReaches(ShownBlocks.faces(shapes("decorated_pot", "decorated_pot/decorated_pot_base", 32, 32),
                "decorated_pot"), Y, 0, 19.9);
        BlockShapes lectern = shapes("lectern", "enchantment/enchanting_table_book", 64, 32);
        Assertions.assertTrue(ShownBlocks.faces(lectern, "lectern[has_book=false]").isEmpty());
        Assertions.assertFalse(ShownBlocks.faces(lectern, "lectern[has_book=true]").isEmpty());
        assertReaches(ShownBlocks.faces(shapes("conduit", "conduit/base", 32, 16), "conduit"), Y, 5, 11);
        assertReaches(ShownBlocks.faces(shapes("end_portal", "end_portal/end_portal", 256, 256), "end_portal"), Y, 6, 12);
    }

    @Test
    void golemsStandAsTheyWereMade() throws IOException {
        BlockShapes shapes = shapes("waxed_exposed_copper_golem_statue", "copper_golem/copper_golem_exposed", 64, 64);
        String state = "waxed_exposed_copper_golem_statue[facing=south,copper_golem_pose=";
        assertReaches(ShownBlocks.faces(shapes, state + "standing]"), X, 1, 15);
        // One leg is up in the air when it runs, both arms are when it is a star, and it sits lower
        double standing = ShownBlocks.highest(ShownBlocks.faces(shapes, state + "standing]"), Y);
        Assertions.assertTrue(ShownBlocks.highest(ShownBlocks.faces(shapes, state + "sitting]"), Y) < standing - 2);
        Assertions.assertTrue(ShownBlocks.lowest(ShownBlocks.faces(shapes, state + "star]"), X) < 0);
        Assertions.assertTrue(ShownBlocks.highest(ShownBlocks.faces(shapes, state + "running]"), Z) > 14);
    }
}
