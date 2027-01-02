package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** One sees through below whatever floats, however wide it is, but not into halls and caves. */
@Execution(ExecutionMode.CONCURRENT)
class OpenAirTest {

    private static final int AIR = 0;
    private static final int STONE = RandomWorld.KINDS.indexOf("minecraft:stone");
    private static final int GLASS = RandomWorld.KINDS.indexOf("minecraft:glass");
    private static final int LEAVES = RandomWorld.KINDS.indexOf("minecraft:oak_leaves");
    private static final int BRICKS = RandomWorld.KINDS.indexOf("minecraft:bricks");
    /** The land goes up to this layer. */
    private static final int LAND = 100;
    /** The middle of the patch, below which everything here is built. */
    private static final int MIDDLE = Patch.SIZE / 2;
    private static final int FIRST = -5;
    private static final int LAST = 20;

    private RandomWorld world = flat(LAST);

    private static @NotNull RandomWorld flat(int lastX) {
        RandomWorld world = new RandomWorld(new Random(1), new ChunkPlace(FIRST, FIRST), new ChunkPlace(lastX, LAST));
        world.fill(FIRST * 16, LAND + 1, FIRST * 16, lastX * 16 + 15, LAND + 60, LAST * 16 + 15, AIR);
        world.fill(FIRST * 16, 0, FIRST * 16, lastX * 16 + 15, LAND, LAST * 16 + 15, STONE);
        return world;
    }

    /** Something as wide as that around the middle. */
    private void put(int wide, int fromY, int toY, int kind) {
        int from = MIDDLE - wide / 2;
        this.world.fill(from, fromY, from, from + wide - 1, toY, from + wide - 1, kind);
    }

    /** Floor, walls and roof, with so much air in between. */
    private void hall(int wide, int high) {
        put(wide, LAND, LAND + high + 3, BRICKS);
        put(wide - 2, LAND + 1, LAND + high, AIR);
    }

    /**
     * What is drawn in one place.
     *
     * @param cells      of the levels 0, 1 and 2
     * @param ground     how high the land is from level 3 on
     * @param isFloating whether something hovers above that
     */
    private record Seen(@NotNull List<Integer> cells, int ground, boolean isFloating) {
    }

    private @NotNull Patch draw(@NotNull WorldKind kind) {
        return new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, kind), this.world);
    }

    private static @NotNull Seen look(@NotNull Patch patch, int x, int y) {
        Patch.Ground ground = patch.ground().getFirst();
        int spot = MIDDLE / Patch.Ground.SPOT * ground.wide() + x / Patch.Ground.SPOT;
        return new Seen(List.of(cell(patch, 0, x, y), cell(patch, 1, x, y), cell(patch, 2, x, y)), ground.heights()[spot],
                ground.floating()[spot] != 0);
    }

    private static int cell(@NotNull Patch patch, int level, int x, int y) {
        int wide = Piece.CELLS << level;
        return cell(patch, level, x / wide, x % wide >> level, y >> level);
    }

    /** @param x in cells from the edge of the piece, and -1 for the column beside it */
    private static int cell(@NotNull Patch patch, int level, int pieceX, int x, int layer) {
        int wide = Piece.CELLS << level;
        Piece found = patch.pieces().stream().filter(one -> one.level() == level && one.x() == pieceX && one.z() == MIDDLE / wide)
                .findFirst().orElseThrow();
        PieceReader piece = new PieceReader(PieceReader.bytes(found.content()));
        return layer < piece.lowest() ? Looks.HIDDEN : layer >= piece.lowest() + piece.layers() ? Looks.AIR
                : piece.cell(x, layer, MIDDLE % wide >> level);
    }

    /** At the ground, halfway up and right below the roof. */
    private void checkOpen(@NotNull WorldKind kind, int x, int high) {
        Patch patch = draw(kind);
        for (int y : new int[] {LAND + 4, LAND + high / 2, LAND + high - 4}) {
            Seen seen = look(patch, x, y);
            Assertions.assertEquals(List.of(Looks.AIR, Looks.AIR, Looks.AIR), seen.cells, "at layer " + y);
            Assertions.assertEquals(LAND + 1, seen.ground);
            Assertions.assertTrue(seen.isFloating);
        }
    }

    private void checkClosed(@NotNull WorldKind kind, int high, int roof) {
        Seen seen = look(draw(kind), MIDDLE, LAND + high / 2);
        Assertions.assertEquals(List.of(Looks.HIDDEN, Looks.HIDDEN, Looks.HIDDEN), seen.cells);
        Assertions.assertEquals(roof, seen.ground, "nothing hovers above a closed hall");
        Assertions.assertFalse(seen.isFloating);
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 44, 64, 110, 250})
    void oneSeesThroughBelowAPlatform(int wide) {
        put(wide, LAND + 41, LAND + 43, STONE);
        checkOpen(WorldKind.LAND, MIDDLE, 40);
    }

    /** Its hull has rooms, which stay closed. */
    @Test
    void oneSeesThroughBelowAShipInTheAir() {
        this.world.fill(MIDDLE - 40, LAND + 60, MIDDLE - 90, MIDDLE + 40, LAND + 130, MIDDLE + 90, BRICKS);
        this.world.fill(MIDDLE - 38, LAND + 62, MIDDLE - 88, MIDDLE + 38, LAND + 128, MIDDLE + 88, AIR);
        this.world.fill(MIDDLE - 5, LAND + 50, MIDDLE - 90, MIDDLE + 5, LAND + 59, MIDDLE + 90, BRICKS);
        checkOpen(WorldKind.LAND, MIDDLE, 49);
        Assertions.assertEquals(List.of(Looks.HIDDEN, Looks.HIDDEN, Looks.HIDDEN), look(draw(WorldKind.LAND), MIDDLE, LAND + 95).cells);
    }

    @Test
    void oneSeesThroughBelowTheCrownOfATree() {
        put(90, LAND + 41, LAND + 60, LEAVES);
        put(6, LAND + 1, LAND + 45, BRICKS);
        checkOpen(WorldKind.LAND, MIDDLE - 20, 40);
    }

    @ParameterizedTest
    @ValueSource(ints = {80, 150, 250})
    void aHallStaysClosed(int wide) {
        hall(wide, 60);
        checkClosed(WorldKind.LAND, 60, LAND + 64);
    }

    /** Beyond what is read around the patch nobody knows whether the hall ends, so it counts as closed. */
    @Test
    void aHallThatIsWiderThanAllThatIsReadStaysClosed() {
        this.world.fill(FIRST * 16, LAND + 61, FIRST * 16, LAST * 16 + 15, LAND + 63, LAST * 16 + 15, BRICKS);
        checkClosed(WorldKind.LAND, 60, LAND + 64);
    }

    @Test
    void aDoorOrAWindowDoesNotOpenAHall() {
        hall(110, 60);
        int west = MIDDLE - 55;
        this.world.fill(west, LAND + 1, MIDDLE, west, LAND + 4, MIDDLE + 3, AIR);
        checkClosed(WorldKind.LAND, 60, LAND + 64);
        this.world.fill(west, LAND + 1, MIDDLE - 50, west, LAND + 60, MIDDLE + 50, GLASS);
        checkClosed(WorldKind.LAND, 60, LAND + 64);
    }

    /** Its walls stand on the ground, so nothing seems to hover. */
    @Test
    void oneSeesIntoAHallWithoutAFront() {
        hall(110, 60);
        int west = MIDDLE - 55;
        this.world.fill(west, LAND + 1, MIDDLE - 54, west, LAND + 60, MIDDLE + 53, AIR);
        checkOpen(WorldKind.LAND, MIDDLE, 60);
        Assertions.assertEquals(LAND + 64, look(draw(WorldKind.LAND), MIDDLE + 54, LAND + 30).ground);
    }

    @Test
    void aCaveStaysClosedAlsoWhenAShaftLeadsIntoIt() {
        put(110, LAND - 80, LAND - 20, AIR);
        checkClosed(WorldKind.LAND, -100, LAND + 1);
        this.world.fill(MIDDLE - 50, LAND - 20, MIDDLE - 50, MIDDLE - 45, LAND, MIDDLE - 45, AIR);
        checkClosed(WorldKind.LAND, -100, LAND + 1);
    }

    /** Where the world ends, what lies below it does not begin. */
    @Test
    void landThatIsNotThereYetOpensNothing() {
        put(110, LAND - 80, LAND - 20, AIR);
        PatchBuilder.Chunks half = (x, z) -> x < MIDDLE / 16 + 1 ? this.world.at(x, z) : List.of();
        Patch patch = new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, WorldKind.LAND), half);
        Assertions.assertEquals(Looks.HIDDEN, cell(patch, 0, MIDDLE - 40, LAND - 50));
    }

    @Test
    void anIslandAboveAnotherLeavesTheAirBetweenThem() {
        put(110, LAND + 41, LAND + 43, STONE);
        checkOpen(WorldKind.FLOATING, MIDDLE, 40);
        hall(110, 60);
        checkClosed(WorldKind.FLOATING, 60, LAND + 64);
    }

    /** Where one patch sees air and the next nothing, one would look through the ground. The second one does not know that the hall has no front. */
    @ParameterizedTest
    @ValueSource(ints = {100, 180, 240, 300})
    void twoPatchesSayTheSameOfAHallAtTheirEdge(int front) {
        this.world = flat(LAST + 16);
        this.world.fill(front, LAND, 60, 420, LAND + 63, 190, BRICKS);
        this.world.fill(front, LAND + 1, 61, 419, LAND + 60, 189, AIR);
        // A builder uses the memory of its pieces again
        Patch west = new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(0, 0, WorldKind.LAND), this.world);
        Patch east = new PatchBuilder(new RandomWorld.KnownLooks()).build(new PatchView(1, 0, WorldKind.LAND), this.world);
        for (int level = 0; level < 3; level++) {
            for (int y = LAND; y < LAND + 70; y += 1 << level) {
                // The last column of one, and the one that the other has beside its first. Only the colour of its cells may differ
                boolean isAir = cell(west, level, Patch.SIZE - 1, y) == Looks.AIR;
                Assertions.assertEquals(isAir, cell(east, level, Patch.SIZE / (Piece.CELLS << level), -1, y >> level) == Looks.AIR,
                        "level " + level + ", layer " + y);
            }
        }
    }

    /** All of a world with a roof is a cave, and its ledges are rock. */
    @Test
    void ledgesInAWorldWithARoofStayAsTheyWere() {
        put(110, LAND + 41, LAND + 43, STONE);
        checkClosed(WorldKind.ROOFED, 40, LAND + 44);
    }
}
