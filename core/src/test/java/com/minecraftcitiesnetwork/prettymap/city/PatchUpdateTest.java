package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** After any change, drawing only what is different has to give the same as drawing everything again. */
@Execution(ExecutionMode.CONCURRENT)
class PatchUpdateTest {

    private static final int CHANGES = Integer.getInteger("prettymap.changes", 40);
    private static final int X = -1;
    private static final int Z = 2;
    private static final int CHUNKS = Patch.SIZE / 16;
    private static final int MARGIN = PatchBuilder.MARGIN / 16;

    private final Random random = new Random(Long.getLong("prettymap.seed", 7));

    @ParameterizedTest
    @EnumSource(WorldKind.class)
    void aChangeGivesTheSameAsDrawingAllAgain(WorldKind kind) {
        change(Sight.of(kind), null);
    }

    @ParameterizedTest
    @EnumSource(WorldKind.class)
    void aChangeDoesSoWithAnotherRoofAndLessDaylight(WorldKind kind) {
        change(new Sight(kind, 60, 7), null);
    }

    /** Where the land ends in a slant across the patch, and has a hole. */
    @ParameterizedTest
    @EnumSource(WorldKind.class)
    void aChangeAtTheEndOfTheLandDoesSoToo(WorldKind kind) {
        BitSet leftOut = new BitSet();
        for (int i = 0; i < PatchBuilder.WIDE * PatchBuilder.WIDE; i++) {
            int x = i % PatchBuilder.WIDE;
            int z = i / PatchBuilder.WIDE;
            leftOut.set(i, x + z / 2 > 230 || Math.hypot(x - 90, z - 110) < 21);
        }
        change(Sight.of(kind), leftOut);
    }

    private void change(@NotNull Sight sight, @Nullable BitSet leftOut) {
        RandomWorld world = new RandomWorld(this.random, new ChunkPlace(X * CHUNKS - MARGIN, Z * CHUNKS - MARGIN),
                new ChunkPlace((X + 1) * CHUNKS + MARGIN - 1, (Z + 1) * CHUNKS + MARGIN - 1));
        if (sight.kind() == WorldKind.ROOFED) {
            world.fill(X * Patch.SIZE - 32, 150, Z * Patch.SIZE - 32, X * Patch.SIZE + 287, 180, Z * Patch.SIZE + 287, 1);
        }
        world.built();
        PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
        PatchView view = new PatchView(X, Z, sight, leftOut);
        Map<String, String> drawn = new TreeMap<>();
        note(drawn, builder.build(view, world));
        for (int i = 0; i < CHANGES; i++) {
            List<String> changes = new ArrayList<>();
            for (int left = this.random.nextInt(4) == 0 ? 6 : 1; left > 0; left--) {
                int x = X * Patch.SIZE + place();
                int z = Z * Patch.SIZE + place();
                changes.add(x + ", " + z);
                world.change(x, z);
            }
            note(drawn, builder.update(view, world.built(), world));
            check(drawn, builder.build(new PatchView(X, Z, sight, leftOut), world), () -> "after a change at " + changes);
        }
        world.checkThatNobodyWroteIntoIt();
    }

    private static void check(@NotNull Map<String, String> drawn, @NotNull Patch whole, @NotNull Supplier<String> when) {
        Map<String, String> expected = new TreeMap<>();
        note(expected, whole);
        for (Map.Entry<String, String> piece : expected.entrySet()) {
            Assertions.assertEquals(piece.getValue(), drawn.get(piece.getKey()), () -> piece.getKey() + " " + when.get());
        }
    }

    /** Whether the air of a large hall lies in the open depends on a wall far away from most of it. */
    @ParameterizedTest
    @ValueSource(ints = {50, 58, 150, 240})
    void aWallClosesAllOfAHall(int wide) {
        RandomWorld world = new RandomWorld(this.random, new ChunkPlace(X * CHUNKS - MARGIN, Z * CHUNKS - MARGIN),
                new ChunkPlace((X + 1) * CHUNKS + MARGIN - 1, (Z + 1) * CHUNKS + MARGIN - 1));
        int stone = RandomWorld.KINDS.indexOf("minecraft:stone");
        int x = X * Patch.SIZE - 10;
        int z = Z * Patch.SIZE + 20;
        world.fill(x, 40, z, x + wide, 100, z + 120, stone);
        world.fill(x + 1, 41, z + 1, x + wide - 1, 97, z + 119, 0);
        world.built();
        PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
        PatchView view = new PatchView(X, Z, WorldKind.LAND);
        Map<String, String> drawn = new TreeMap<>();
        note(drawn, builder.build(view, world));
        for (int i = 0; i < 4; i++) {
            Map<String, String> before = new TreeMap<>(drawn);
            world.fill(x, 41, z + 1, x, 97, z + 119, i % 2 == 0 ? 0 : stone);
            note(drawn, builder.update(view, world.built(), world));
            String step = "front " + i;
            check(drawn, builder.build(new PatchView(X, Z, WorldKind.LAND), world), () -> step);
            // The piece of level 1 that holds the far end of the hall
            Assertions.assertNotEquals(before.get("1/" + (x + wide - 1 >> 7) + "_" + (z + 60 >> 7)),
                    drawn.get("1/" + (x + wide - 1 >> 7) + "_" + (z + 60 >> 7)), step);
        }
    }

    /** Real blocks below a platform that is no wider than this are lit from its sides, so only the rough cells look different. */
    @Test
    void aMastFarAwayChangesOnlyTheRoughCellsBelowAPlatform() {
        RandomWorld world = new RandomWorld(new Random(1), new ChunkPlace(X * CHUNKS - MARGIN, Z * CHUNKS - MARGIN),
                new ChunkPlace((X + 1) * CHUNKS + MARGIN - 1, (Z + 1) * CHUNKS + MARGIN - 1));
        int stone = RandomWorld.KINDS.indexOf("minecraft:stone");
        int x = X * Patch.SIZE + 96;
        int z = Z * Patch.SIZE + 96;
        world.fill(x - 64, 0, z - 64, x + 111, 40, z + 111, stone);
        world.fill(x - 64, 41, z - 64, x + 111, 90, z + 111, 0);
        world.fill(x, 101, z, x + 47, 103, z + 47, stone);
        for (int chunk = 0; chunk < 25; chunk++) {
            if (chunk % 5 % 4 == 0 || chunk / 5 % 4 == 0) {
                // In the corner that is farthest from the platform
                int mastX = x - 16 + chunk % 5 * 16 + (chunk % 5 < 2 ? 0 : 15);
                int mastZ = z - 16 + chunk / 5 * 16 + (chunk / 5 < 2 ? 0 : 15);
                world.fill(mastX, 41, mastZ, mastX, 100, mastZ, stone);
            }
        }
        world.built();
        PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
        PatchView view = new PatchView(X, Z, WorldKind.LAND);
        Map<String, String> drawn = new TreeMap<>();
        note(drawn, builder.build(view, world));
        for (int kind : new int[] {0, stone}) {
            // The one in the middle of the west side
            world.fill(x - 16, 41, z + 31, x - 16, 100, z + 31, kind);
            note(drawn, builder.update(view, world.built(), world));
            check(drawn, builder.build(new PatchView(X, Z, WorldKind.LAND), world), () -> "with a mast of " + kind);
        }
    }

    /** The water has the colour of its own biome only while it is seen, and daylight comes from the chunk beside it. */
    @Test
    void aShaftShowsTheWaterOfTheChunkBesideIt() {
        RandomWorld world = new RandomWorld(new Random(1), new ChunkPlace(X * CHUNKS - MARGIN, Z * CHUNKS - MARGIN),
                new ChunkPlace((X + 1) * CHUNKS + MARGIN - 1, (Z + 1) * CHUNKS + MARGIN - 1));
        int stone = RandomWorld.KINDS.indexOf("minecraft:stone");
        int x = X * Patch.SIZE + 96;
        int z = Z * Patch.SIZE + 96;
        world.fill(x - 64, 0, z - 64, x + 95, 70, z + 79, stone);
        world.fill(x - 64, 71, z - 64, x + 95, 120, z + 79, 0);
        world.biome(x - 64, 0, z - 64, x + 95, 383, z + 79, "minecraft:plains");
        world.biome(x + 16, 0, z, x + 31, 63, z + 15, "test:cold");
        world.fill(x + 6, 59, z + 4, x + 28, 62, z + 7, 0);
        world.fill(x + 16, 59, z + 4, x + 28, 59, z + 7, RandomWorld.KINDS.indexOf("minecraft:water"));
        world.built();
        PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
        PatchView view = new PatchView(X, Z, WorldKind.LAND);
        Map<String, String> drawn = new TreeMap<>();
        note(drawn, builder.build(view, world));
        for (int kind : new int[] {0, stone}) {
            world.fill(x + 6, 63, z + 4, x + 6, 70, z + 4, kind);
            note(drawn, builder.update(view, world.built(), world));
            check(drawn, builder.build(new PatchView(X, Z, WorldKind.LAND), world), () -> "with a shaft of " + kind);
        }
    }

    /** Changes at random hardly ever hit those few columns alone. */
    @Test
    void whatStandsBesideThePatchShadesItsEdge() {
        RandomWorld world = new RandomWorld(this.random, new ChunkPlace(X * CHUNKS - MARGIN, Z * CHUNKS - MARGIN),
                new ChunkPlace((X + 1) * CHUNKS + MARGIN - 1, (Z + 1) * CHUNKS + MARGIN - 1));
        int stone = RandomWorld.KINDS.indexOf("minecraft:stone");
        world.fill(X * Patch.SIZE - 32, 0, Z * Patch.SIZE - 32, X * Patch.SIZE + 287, 70, Z * Patch.SIZE + 287, stone);
        world.built();
        PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
        PatchView view = new PatchView(X, Z, WorldKind.LAND);
        Map<String, String> drawn = new TreeMap<>();
        note(drawn, builder.build(view, world));
        for (int beside : new int[] {-2, -1, Patch.SIZE + 1, Patch.SIZE}) {
            for (boolean isNorthOrSouth : new boolean[] {true, false}) {
                int x = X * Patch.SIZE + (isNorthOrSouth ? 40 : beside);
                int z = Z * Patch.SIZE + (isNorthOrSouth ? beside : 40);
                String before = drawn.get("8/" + X + "_" + Z);
                world.fill(x, 71, z, isNorthOrSouth ? x + 3 : x, 75, isNorthOrSouth ? z : z + 3, stone);
                note(drawn, builder.update(view, world.built(), world));
                Assertions.assertNotEquals(before, drawn.get("8/" + X + "_" + Z), "shade of " + x + ", " + z);
                check(drawn, builder.build(new PatchView(X, Z, WorldKind.LAND), world), () -> "with something at " + x + ", " + z);
            }
        }
    }

    /** Anywhere, but mostly at the edges of chunks, pieces, files and patches. */
    private int place() {
        int any = this.random.nextInt(-MARGIN * 16, Patch.SIZE + MARGIN * 16);
        return this.random.nextBoolean() ? any
                : Math.clamp(Math.round(any / 64f) * 64L + this.random.nextInt(-2, 2), -32, 287);
    }

    private static void note(@NotNull Map<String, String> drawn, @NotNull Patch patch) {
        for (Piece piece : patch.pieces()) {
            byte[] content = piece.content() == null ? new byte[0] : PieceReader.bytes(piece.content());
            drawn.put(piece.level() + "/" + piece.x() + "_" + piece.z(), Arrays.hashCode(content) + " " + content.length);
        }
        for (Patch.Ground ground : patch.ground()) {
            for (int i = 0; i < ground.heights().length; i++) {
                drawn.put("ground " + (ground.x() + i % ground.wide()) + ", " + (ground.z() + i / ground.wide()),
                        ground.heights()[i] + " " + Integer.toHexString(ground.colours()[i])
                                + " " + ground.floating()[i]);
            }
        }
    }
}
