package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OutlineTest {

    /** A square of 10 x 10 blocks without the 5 x 5 at its far corner. */
    private static final List<int[]> BENT = List.of(new int[] {0, 0}, new int[] {9, 0}, new int[] {9, 4}, new int[] {4, 4},
            new int[] {4, 9}, new int[] {0, 9});
    private static final Set<Shape.Corner> AROUND = Set.of(new Shape.Corner(0, 0), new Shape.Corner(10, 0),
            new Shape.Corner(10, 5), new Shape.Corner(5, 5), new Shape.Corner(5, 10), new Shape.Corner(0, 10));

    @Test
    void theBlocksInTheCornersAreInside() {
        List<Shape.Corner> outline = Outline.ofBlocks(BENT);
        Assertions.assertEquals(AROUND, Set.copyOf(outline));
        Assertions.assertEquals(75, Outline.area(outline));
    }

    @Test
    void theOtherWayRoundIsTheSame() {
        Assertions.assertEquals(AROUND, Set.copyOf(Outline.ofBlocks(BENT.reversed())));
    }

    @Test
    void blocksAlongASideAndTwiceTheSameChangeNothing() {
        List<int[]> blocks = List.of(new int[] {5, 0}, new int[] {9, 0}, new int[] {9, 0}, new int[] {9, 4}, new int[] {4, 4},
                new int[] {4, 9}, new int[] {0, 9}, new int[] {0, 0}, new int[] {5, 0});
        Assertions.assertEquals(AROUND, Set.copyOf(Outline.ofBlocks(blocks)));
        Assertions.assertEquals(6, Outline.ofBlocks(blocks).size());
    }

    @Test
    void aBoxIsTheSameBothWays() {
        List<Shape.Corner> box = Outline.ofBox(-10, 20, -1, 24);
        Assertions.assertEquals(50, Outline.area(box));
        Assertions.assertEquals(Set.copyOf(box), Set.copyOf(Outline.ofBlocks(List.of(new int[] {-10, 20}, new int[] {-1, 20},
                new int[] {-1, 24}, new int[] {-10, 24}))));
    }
}
