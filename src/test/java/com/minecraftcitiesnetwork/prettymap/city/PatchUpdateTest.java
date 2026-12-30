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
    }

    private static void check(@NotNull Map<String, String> drawn, @NotNull Patch whole, @NotNull Supplier<String> when) {
        Map<String, String> expected = new TreeMap<>();
        note(expected, whole);
        for (Map.Entry<String, String> piece : expected.entrySet()) {
            Assertions.assertEquals(piece.getValue(), drawn.get(piece.getKey()), () -> piece.getKey() + " " + when.get());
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
