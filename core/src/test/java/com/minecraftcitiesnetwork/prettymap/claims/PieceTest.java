package com.minecraftcitiesnetwork.prettymap.claims;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.LongStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PieceTest {

    private static final int SIZE = 16;

    /** Each letter is a claimed block, and each line one row farther south. */
    private static Blocks land(String... rows) {
        LongStream.Builder blocks = LongStream.builder();
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows[z].length(); x++) {
                if (rows[z].charAt(x) != ' ') {
                    blocks.add(Blocks.at(x, z));
                }
            }
        }
        return Blocks.of(blocks.build().toArray());
    }

    private static List<Shape.Corner> corners(int... numbers) {
        List<Shape.Corner> corners = new ArrayList<>();
        for (int i = 0; i < numbers.length; i += 2) {
            corners.add(new Shape.Corner(numbers[i], numbers[i + 1]));
        }
        return corners;
    }

    @Test
    void joinedBlocksHaveOneOutlineWithoutCornersOnStraightSides() {
        List<Piece> pieces = Piece.of(land("XXX", "X"), SIZE);
        Assertions.assertEquals(1, pieces.size());
        Assertions.assertEquals(corners(0, 0, 48, 0, 48, 16, 16, 16, 16, 32, 0, 32), pieces.getFirst().outline());
        Assertions.assertEquals(List.of(), pieces.getFirst().holes());
    }

    @Test
    void whatIsNotClaimedInsideIsAGap() {
        Piece piece = Piece.of(land("XXXX", "X  X", "XXXX"), SIZE).getFirst();
        Assertions.assertEquals(4, piece.outline().size());
        Assertions.assertEquals(1, piece.holes().size());
        Assertions.assertEquals(new HashSet<>(corners(16, 16, 48, 16, 48, 32, 16, 32)), new HashSet<>(piece.holes().getFirst()));
        Assertions.assertEquals(1, ((Shape.Ground) piece.marker().build().shape()).holes().size());
    }

    @Test
    void blocksThatMeetInACornerOnlyAreTwoPieces() {
        Assertions.assertEquals(2, Piece.of(land("X ", " X"), SIZE).size());
        Assertions.assertEquals(2, Piece.of(land("X X"), SIZE).size());
    }

    @Test
    void landInsideAGapIsAPieceOfItsOwn() {
        List<Piece> pieces = Piece.of(land("XXXXX", "X   X", "X X X", "X   X", "XXXXX"), SIZE);
        Assertions.assertEquals(List.of(16, 1), pieces.stream().map(piece -> piece.blocks().count()).toList());
        Assertions.assertEquals(List.of(1, 0), pieces.stream().map(piece -> piece.holes().size()).toList());
    }

    @Test
    void theSizeOfABlockIsThatOfTheServerAndPlacesCanLieWestAndNorth() {
        Assertions.assertEquals(new HashSet<>(corners(-40, -80, -30, -80, -30, -70, -40, -70)),
                new HashSet<>(Piece.of(Blocks.of(Blocks.at(-4, -8)), 10).getFirst().outline()));
    }

    @Test
    void aPieceKeepsItsNameWhileItsFirstBlockStays() {
        String before = Piece.of(land(" XX", " XX"), SIZE).getFirst().name();
        Assertions.assertEquals(before, Piece.of(land(" XXX", " XX"), SIZE).getFirst().name());
        Assertions.assertEquals("1,0", before);
    }

    @Test
    void theMiddleLiesOnTheLandEvenOfARing() {
        Shape.Corner middle = Piece.of(land("XXXXX", "X   X", "X   X", "X   X", "XXXXX"), SIZE).getFirst().middle();
        Assertions.assertTrue(land("XXXXX", "X   X", "X   X", "X   X", "XXXXX")
                .has((int) middle.x() / SIZE, (int) middle.z() / SIZE), middle.toString());
        Assertions.assertEquals(new Shape.Corner(24, 24), Piece.of(land("XXX", "XXX", "XXX"), SIZE).getFirst().middle());
    }

    /** Any land at all: the pieces together hold what is claimed and nothing else. */
    @Test
    void theOutlinesOfAnyLandHoldWhatIsClaimedAndNothingElse() {
        Random random = new Random(5);
        for (int round = 0; round < 200; round++) {
            double share = random.nextDouble();
            Blocks land = Blocks.of(LongStream.range(0, 400).filter(i -> random.nextDouble() < share)
                    .map(i -> Blocks.at((int) (i % 20) - 10, (int) (i / 20) - 10)).toArray());
            List<Piece> pieces = Piece.of(land, 1);
            for (int x = -11; x <= 10; x++) {
                for (int z = -11; z <= 10; z++) {
                    double atX = x + .5;
                    double atZ = z + .5;
                    long times = pieces.stream().filter(piece -> isInside(piece.outline(), atX, atZ)
                            && piece.holes().stream().noneMatch(hole -> isInside(hole, atX, atZ))).count();
                    Assertions.assertEquals(land.has(x, z) ? 1 : 0, times, "round " + round + " at " + x + ", " + z);
                }
            }
        }
    }

    private static boolean isInside(@NotNull List<Shape.Corner> ring, double x, double z) {
        boolean is = false;
        for (int i = 0; i < ring.size(); i++) {
            Shape.Corner a = ring.get(i);
            Shape.Corner b = ring.get((i + 1) % ring.size());
            if (a.z() > z != b.z() > z && x < a.x() + (z - a.z()) / (b.z() - a.z()) * (b.x() - a.x())) {
                is = !is;
            }
        }
        return is;
    }

    @Test
    void landWithMoreCornersThanAMarkerCanHaveIsCutInParts() {
        // A comb: every other block of every other row is missing
        Blocks comb = Blocks.of(LongStream.range(0, 200 * 200).filter(i -> i % 200 % 2 == 0 || i / 200 % 2 == 0)
                .map(i -> Blocks.at((int) (i % 200), (int) (i / 200))).toArray());
        List<Piece> pieces = Piece.of(comb, SIZE);
        Assertions.assertTrue(pieces.size() > 1);
        Assertions.assertEquals(comb.count(), pieces.stream().mapToInt(piece -> piece.blocks().count()).sum());
        Set<String> names = new HashSet<>();
        for (Piece piece : pieces) {
            Marker marker = Assertions.assertDoesNotThrow(() -> piece.marker().build());
            Assertions.assertInstanceOf(Shape.Ground.class, marker.shape());
            Assertions.assertTrue(names.add(piece.name()), "each has a name of its own");
        }
    }
}
