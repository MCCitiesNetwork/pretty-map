package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

@Execution(ExecutionMode.CONCURRENT)
class PatchBuilderTest {

    /** Stone from the bottom up to 16 layers, with a closed cave in every chunk. */
    private static final int HIGH = 16;

    private static @NotNull List<ChunkSection> chunk(int x, int z) {
        long[] data = new long[256];
        // Kind 1, air, at 8, 8, 8
        int at = 8 << 8 | 8 << 4 | 8;
        data[at / 16] = 1L << at % 16 * 4;
        return List.of(new ChunkSection(-4, new String[] {"stone", "air"}, data));
    }

    @Test
    void onlyWhatDaylightReachesIsKept() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), PatchBuilderTest::chunk);
        PieceReader piece = new PieceReader(PieceReader.bytes(patch.pieces().getFirst().content()));
        Assertions.assertEquals(1, piece.cell(8, HIGH - 1, 8));
        Assertions.assertEquals(Looks.AIR, piece.cell(8, HIGH, 8));
        Assertions.assertEquals(HIGH - 2, piece.lowest(), "the hidden layers below are left out");
        Assertions.assertEquals(Looks.HIDDEN, piece.cell(8, HIGH - 2, 8));
    }

    @Test
    void aPatchHasAllItsPiecesAndTheGround() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(-1, 2, WorldKind.LAND), PatchBuilderTest::chunk);
        Assertions.assertEquals(22, patch.pieces().size(), "16, 4 and 1, and a picture for afar");
        Assertions.assertEquals(-4, patch.pieces().getFirst().x());
        Assertions.assertEquals(8, patch.pieces().getFirst().z());
        Assertions.assertEquals(HIGH, patch.ground().getFirst().heights()[0]);
        Assertions.assertEquals(0x646464, patch.ground().getFirst().colours()[5]);
    }

    @Test
    void emptyLandHasNoPieces() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> List.of());
        Assertions.assertTrue(patch.pieces().stream().allMatch(piece -> piece.content() == null));
        Assertions.assertEquals(0, patch.ground().getFirst().heights()[0]);
    }

    /** Two sections of rock with a tunnel to the east in the upper one, which starts at the bottom of a shaft with a lid at x. */
    private static @NotNull PieceReader tunnel(int shaft, @NotNull String lid) {
        PatchBuilder.Chunks land = (x, z) -> {
            long[] data = new long[256];
            for (int i = 0; i < 16 && z == 0; i++) {
                int from = x * 16 + i;
                for (int y = 8; y < 16 && from >= shaft; y++) {
                    int at = y << 8 | 8 << 4 | i;
                    data[at / 16] |= (from > shaft && y > 8 ? 0L : y == 15 ? 2L : 1L) << at % 16 * 4;
                }
            }
            return List.of(new ChunkSection(-4, new String[] {"minecraft:stone"}, null),
                    new ChunkSection(-3, new String[] {"minecraft:stone", "minecraft:air", lid}, data));
        };
        return reader(new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, WorldKind.LAND), land), 0);
    }

    /** The page leaves out rooms from afar, and the sky would show through a cave that counts as one. */
    @Test
    void cavesAreNoRoomsHoweverDeepTheyAreSeen() {
        PieceReader open = tunnel(2, "minecraft:air");
        for (int x = 2; x <= 2 + 30; x++) {
            Assertions.assertEquals(Looks.AIR, open.cell(x, 24, 8), "at " + x);
        }
        int end = open.cell(2 + 31, 24, 8);
        Assertions.assertTrue(end != Looks.AIR && end < Looks.ROOM, "closed where daylight ends");
        PieceReader shut = tunnel(2, "minecraft:glass");
        Assertions.assertEquals(Looks.ROOM, shut.cell(2, 24, 8));
        Assertions.assertEquals(Looks.ROOM, shut.cell(2 + 30, 24, 8));
    }

    @Test
    void daylightComesFromBeyondThePatch() {
        PieceReader piece = tunnel(-30, "minecraft:air");
        Assertions.assertEquals(Looks.AIR, piece.cell(0, 24, 8));
        Assertions.assertNotEquals(Looks.AIR, piece.cell(1, 24, 8));
    }

    /** 16 layers of floor, 16 of air, and rock from there up to the 192nd layer. */
    private static @NotNull List<ChunkSection> hall(int x, int z) {
        List<ChunkSection> sections = new ArrayList<>();
        for (int y = -4; y < 8; y++) {
            sections.add(new ChunkSection(y, new String[] {y == -3 ? "air" : "stone"}, null));
        }
        return sections;
    }

    @Test
    void aRoofIsLiftedOff() {
        Patch closed = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), PatchBuilderTest::hall);
        Assertions.assertEquals(192, closed.ground().getFirst().heights()[0]);
        Patch open = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.ROOFED), PatchBuilderTest::hall);
        Assertions.assertEquals(16, open.ground().getFirst().heights()[0], "the floor of the hall");
    }

    @Test
    void theRoofIsCutWhereTheOwnerWants() {
        PatchBuilder.Chunks rock = (x, z) -> hall(x, z).stream()
                .map(section -> new ChunkSection(section.y(), new String[] {"stone"}, null)).toList();
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, new Sight(WorldKind.ROOFED, 60, 30), null), rock);
        Assertions.assertEquals(124, patch.ground().getFirst().heights()[0]);
    }

    /** 32 layers of floor, and something thin in the air above it. */
    private static @NotNull List<ChunkSection> plane(int layer, @NotNull String kind) {
        long[] data = new long[256];
        Arrays.fill(data, (layer & 15) * 16, (layer & 15) * 16 + 16, 0x1111111111111111L);
        return List.of(new ChunkSection(-4, new String[] {"stone"}, null), new ChunkSection(-3, new String[] {"stone"}, null),
                new ChunkSection((layer >> 4) - 4, new String[] {"air", kind}, data));
    }

    /** One block of another colour in the middle of the land. */
    @Test
    void singleBlocksAreSeenFromAfar() {
        long[] data = new long[256];
        data[15 * 16 + 5] = 1L << 4 * 9;
        String[] kinds = {"minecraft:stone", "minecraft:glass"};
        Patch patch = new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, WorldKind.LAND),
                (x, z) -> List.of(new ChunkSection(-4, kinds, x == 0 && z == 0 ? data : new long[256])));
        PieceReader blocks = reader(patch, 1);
        int ground = blocks.skin(100, 100);
        int x = 9;
        Assertions.assertNotEquals(ground, blocks.skin(x, 5));
        Assertions.assertEquals(ground, blocks.skin(x + 1, 5));
        Assertions.assertEquals(ground, blocks.skin(x, 6));
        byte[] picture = PieceReader.bytes(content(patch, Picture.FIRST));
        int far = PieceReader.colour(picture, 0, 50, 50);
        Assertions.assertNotEquals(far, PieceReader.colour(picture, 0, x / 2, 2));
        Assertions.assertEquals(far, PieceReader.colour(picture, 0, x / 2 + 1, 2));
    }

    private static @NotNull PieceReader reader(@NotNull Patch patch, int level) {
        return new PieceReader(PieceReader.bytes(content(patch, level)));
    }

    private static @NotNull ByteBuffer content(@NotNull Patch patch, int level) {
        return Objects.requireNonNull(patch.pieces().stream().filter(piece -> piece.level() == level).findFirst()
                .orElseThrow().content());
    }

    /** Without it nothing would tell hills from plains there, as they have no walls. Also where the next patch begins. */
    @Test
    void aStepShadesWhatLiesBelowIt() {
        // The land falls off to the south in the middle of the patch, and rises again beyond its end
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND),
                (x, z) -> plane(z < 8 || z > 15 ? 47 : 40, "stone"));
        byte[] picture = PieceReader.bytes(content(patch, Picture.FIRST));
        Assertions.assertEquals(grey(12), PieceReader.colour(picture, 0, 50, 20));
        Assertions.assertEquals(grey(12), PieceReader.colour(picture, 0, 50, 63), "above the step");
        // The first of two blocks has two of its corners closed, and both see a sixth less of the sky
        Assertions.assertEquals(grey(10), PieceReader.colour(picture, 0, 50, 64), "below it");
        Assertions.assertEquals(grey(12), PieceReader.colour(picture, 0, 50, 65));
        Assertions.assertEquals(grey(10), PieceReader.colour(picture, 0, 50, 127), "below the next one");
        PieceReader blocks = reader(patch, 1);
        Assertions.assertEquals(blocks.skin(50, 20), blocks.skin(50, 64), "single blocks have none, as the page shades them");
    }

    private static int grey(int part) {
        return 1 + (part << 10 | part << 5 | part);
    }

    /** A place in the first patch, where blocks can be put one by one. */
    private interface Blocks {
        @NotNull String at(int x, int y, int z);
    }

    private static @NotNull Patch patch(@NotNull Looks looks, int sections, @NotNull Blocks blocks) {
        return new PatchBuilder(looks).build(new PatchView(0, 0, WorldKind.LAND), (chunkX, chunkZ) -> {
            List<ChunkSection> chunk = new ArrayList<>();
            for (int section = 0; section < sections; section++) {
                List<String> kinds = new ArrayList<>();
                long[] data = new long[256];
                for (int i = 0; i < 4096; i++) {
                    String kind = blocks.at(chunkX * 16 + (i & 15), section * 16 + (i >> 8), chunkZ * 16 + (i >> 4 & 15));
                    if (!kinds.contains(kind)) {
                        kinds.add(kind);
                    }
                    data[i / 16] |= (long) kinds.indexOf(kind) << i % 16 * 4;
                }
                chunk.add(new ChunkSection(section - 4, kinds.toArray(String[]::new), data));
            }
            return chunk;
        });
    }

    @Test
    void whatIsOpenOnlyAboveHasNoColourBesideTheSkin() {
        Patch flat = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), PatchBuilderTest::chunk);
        Assertions.assertEquals(1, reader(flat, 1).cell(8, HIGH / 2 - 1, 8));
        Assertions.assertEquals(1, reader(flat, 2).cell(8, HIGH / 4 - 1, 8));
        Assertions.assertEquals(grey(12), reader(flat, 1).skin(16, 16));
    }

    /** From near by nobody sees what stands behind a wall, and neither the roof on it. */
    @Test
    void wallsHaveTheColourOfTheirOutside() {
        // A house of stone with a roof of bricks, shelves behind its walls and one window
        Patch patch = patch(new RandomWorld.KnownLooks(), 3, (x, y, z) -> {
            int inside = Math.min(Math.min(x - 16, 47 - x), Math.min(z - 16, 47 - z));
            if (y < 16) {
                return "minecraft:stone";
            }
            if (inside < 0 || y > 32) {
                return "minecraft:air";
            }
            if (y == 32) {
                return "minecraft:bricks";
            }
            boolean isWindow = x == 30 && y == 24;
            return inside == 0 ? isWindow ? "minecraft:glass" : "minecraft:stone"
                    : inside == 1 && !isWindow ? "minecraft:bricks" : "minecraft:air";
        });
        Assertions.assertEquals(Looks.ROOM, reader(patch, 0).cell(18, 20, 20), "seen through the window");
        PieceReader cells = reader(patch, 1);
        Assertions.assertEquals(grey(16), cells.cell(8, 10, 10), "a wall with shelves behind it");
        Assertions.assertEquals(grey(16), reader(patch, 2).cell(4, 5, 5));
    }

    /** The page lights all water as it lights land, but from near by the depths of the sea and the sky in it have no light. */
    @Test
    void deepWaterIsNotLighterFromAfar() {
        Patch patch = patch(new TwoKinds(), 2, (x, y, z) -> "water");
        int colour = patch.ground().getFirst().colours()[5];
        double[] day = {1.04, 1.02, .98};
        double[] sky = {169, 205, 234};
        for (int i = 0; i < 3; i++) {
            double seen = .97 * (.65 * 255 + .03 * sky[i]);
            // The ground below shows a little, and has its light. All of it in five bits, as in the pictures
            Assertions.assertEquals(Math.round((seen / day[i] + .03 * 100) * 31 / 255), Math.round((colour >> 16 - 8 * i & 255) * 31 / 255.));
        }
    }

    /**
     * Deep water is added up in one go, and has to give what one block after the other gave. An update would make the same mistake as a full drawing, so no
     * other test notices. Put a new number here when blocks are meant to look different from afar.
     */
    @Test
    void landWithWaterLooksFromAfarAsItDid() {
        CRC32 sum = new CRC32();
        for (int seed = 0; seed < 4; seed++) {
            Random random = new Random(seed);
            RandomWorld world = new RandomWorld(random, new ChunkPlace(-2, -2), new ChunkPlace(17, 17));
            for (int i = 0; i < 30; i++) {
                int x = random.nextInt(-30, 250);
                int y = random.nextInt(20, 90);
                int z = random.nextInt(-30, 250);
                world.fill(x, y, z, x + random.nextInt(90), y + random.nextInt(40), z + random.nextInt(90), RandomWorld.KINDS.indexOf("minecraft:water"));
            }
            new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, WorldKind.LAND), world).pieces().stream().filter(piece -> piece.level() > 0 && piece.content() != null)
                    .sorted(Comparator.comparingInt(Piece::level).thenComparingInt(Piece::x).thenComparingInt(Piece::z)).forEach(piece -> sum.update(piece.content().duplicate()));
        }
        Assertions.assertEquals(2_732_917_626L, sum.getValue());
    }

    /** The open sea around the map takes its colour from the ground, and what lies beside it on the map wears a picture. */
    @Test
    void theSeaHasOneColourFromAfar() {
        for (int sections = 1; sections < 4; sections++) {
            Patch patch = patch(new TwoKinds(), sections, (x, y, z) -> y < 3 ? "red" : "water");
            int worn = PieceReader.colour(PieceReader.bytes(content(patch, Picture.FIRST)), 0, 50, 20) - 1;
            int colour = patch.ground().getFirst().colours()[5];
            Assertions.assertEquals(Math.round((worn >> 10) * 255 / 31f) << 16 | Math.round((worn >> 5 & 31) * 255 / 31f) << 8
                    | Math.round((worn & 31) * 255 / 31f), colour, sections + " sections");
        }
    }

    @Test
    void whatFloatsIsNoTower() {
        // Two chunks wide
        Patch high = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND),
                (x, z) -> x < 2 && z >= 0 && z < 2 ? plane(103, "stone") : plane(103, "air"));
        Assertions.assertEquals(32, high.ground().getFirst().heights()[0]);
        long floating = high.ground().getFirst().floating()[0];
        Assertions.assertEquals(104, Floating.top(floating));
        Assertions.assertEquals(103, Floating.bottom(floating));
        Assertions.assertEquals(0x646464, Floating.colour(floating));
        Patch low = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> plane(40, "stone"));
        Assertions.assertEquals(41, low.ground().getFirst().heights()[0], "a roof");
        Assertions.assertEquals(0, low.ground().getFirst().floating()[0]);
    }

    @Test
    void whatLiesOnTopGivesTheColour() {
        long[] data = new long[256];
        Arrays.fill(data, 0, 16, 0x1111111111111111L);
        Arrays.fill(data, 16, 32, 0x2222222222222222L);
        List<ChunkSection> ground = List.of(new ChunkSection(-4, new String[] {"stone"}, null),
                new ChunkSection(-3, new String[] {"air", "stone", "red"}, data));
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> ground);
        PieceReader piece = reader(patch, 1);
        Assertions.assertEquals(1 + (31 << 10), piece.skin(16, 16), "red");
        int colour = piece.cell(8, 8, 8) - 1;
        Assertions.assertTrue((colour >> 10) > 25, "red");
        Assertions.assertTrue((colour & 31) < 8, "hardly any grey");
    }

    @Test
    void iceShowsFromAfarWhatLiesBelowIt() {
        checkIce(1);
    }

    @Test
    void thickIceIsNotBrighter() {
        checkIce(5);
    }

    private static void checkIce(int layers) {
        long[] data = new long[256];
        Arrays.fill(data, 0, 16 * layers, 0x1111111111111111L);
        List<ChunkSection> ground = List.of(new ChunkSection(-4, new String[] {"red"}, null),
                new ChunkSection(-3, new String[] {"air", "ice"}, data));
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> ground);
        // Half of it is the ice with a quarter of the sky, and the other half the red below
        int colour = patch.ground().getFirst().colours()[5];
        Assertions.assertEquals(220, colour >> 16, 2);
        Assertions.assertEquals(101, colour >> 8 & 255, 2);
        Assertions.assertEquals(109, colour & 255, 2);
    }

    @Test
    void aLilyColoursTheWaterItLiesOn() {
        long[] data = new long[256];
        Arrays.fill(data, 0, 16, 0x1111111111111111L);
        int[] colours = new int[2];
        for (int i = 0; i < 2; i++) {
            List<ChunkSection> pond = List.of(new ChunkSection(-4, new String[] {"water"}, null),
                    new ChunkSection(-3, new String[] {"air", i == 0 ? "air" : "lily"}, data));
            colours[i] = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> pond)
                    .ground().getFirst().colours()[5];
        }
        Assertions.assertTrue((colours[1] >> 16) > (colours[0] >> 16) + 40, "the lily is red");
    }

    @Test
    void aRopeIsNotTheBottomOfABalloon() {
        long balloon = Floating.of(120, 100, 0xff0000);
        long rope = Floating.of(120, 40, 0xff0000);
        Assertions.assertEquals(balloon, Floating.half(balloon, rope, balloon, 0));
        Assertions.assertEquals(balloon, Floating.half(rope, balloon, 0, 0));
        Assertions.assertEquals(rope, Floating.half(rope, balloon, rope, 0));
        Assertions.assertEquals(0, Floating.half(0, rope, 0, 0));
    }

    @Test
    void aRoofOfSlabsIsSeenFromAfar() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), (x, z) -> plane(40, "slab"));
        for (int level = 1; level <= 2; level++) {
            int wanted = level;
            PieceReader piece = new PieceReader(PieceReader.bytes(patch.pieces().stream().filter(one -> one.level() == wanted).findFirst()
                    .orElseThrow().content()));
            Assertions.assertNotEquals(0, piece.cell(8, 40 >> level, 8), "level " + level);
        }
    }

    @Test
    void rockWithoutAHallIsCutFlat() {
        Patch patch = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.ROOFED), (x, z) -> hall(x, z).stream()
                .map(section -> new ChunkSection(section.y(), new String[] {"stone"}, null)).toList());
        Assertions.assertEquals(164, patch.ground().getFirst().heights()[0]);
    }

    @Test
    void belowAnIslandIsNothingButAir() {
        // 16 layers of stone, 80 blocks up, over the whole patch and far beyond
        PatchBuilder.Chunks island = (x, z) -> List.of(new ChunkSection(1, new String[] {"stone"}, null));
        Patch land = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.LAND), island);
        Assertions.assertEquals(94, new PieceReader(PieceReader.bytes(land.pieces().getFirst().content())).lowest());
        Patch floating = new PatchBuilder(new TwoKinds()).build(new PatchView(0, 0, WorldKind.FLOATING), island);
        PieceReader piece = new PieceReader(PieceReader.bytes(floating.pieces().getFirst().content()));
        Assertions.assertEquals(79, piece.lowest(), "air right below it, and nothing further down");
        Assertions.assertEquals(1, piece.cell(8, 80, 8));
        Assertions.assertEquals(1, piece.cell(8, 95, 8));
    }

    /** Air, and grey stone. */
    private static final class TwoKinds implements Looks {

        private final List<String> names = new ArrayList<>(List.of("air", "stone"));

        @Override
        public int numberOf(@NotNull String state) {
            if (!this.names.contains(state)) {
                this.names.add(state);
            }
            return this.names.indexOf(state);
        }

        @Override
        public boolean isSolid(int state) {
            return state == 1;
        }

        @Override
        public boolean isGlass(int state) {
            return false;
        }

        @Override
        public boolean isWater(int state) {
            return this.names.get(state).equals("water");
        }

        @Override
        public float dense(int state) {
            return this.names.get(state).equals("ice") ? .5f : 1;
        }

        @Override
        public int colour(int state) {
            return state == 0 ? 0 : List.of("red", "lily").contains(this.names.get(state)) ? 0xff0000 : 0x646464;
        }

        @Override
        public float fill(int state) {
            return state == 1 ? 1 : state > 1 && !this.names.get(state).equals("lily") ? .6f : 0;
        }
    }
}
