package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** The edge around blocks. GriefPrevention names the blocks in the corners, which belong to the claim themselves. */
final class Outline {

    private Outline() {
    }

    static @NotNull List<Shape.Corner> ofBox(int lowX, int lowZ, int highX, int highZ) {
        return List.of(new Shape.Corner(lowX, lowZ), new Shape.Corner(highX + 1.0, lowZ),
                new Shape.Corner(highX + 1.0, highZ + 1.0), new Shape.Corner(lowX, highZ + 1.0));
    }

    /**
     * Moves each side out by half a block from the middle of its blocks.
     *
     * @param blocks the x and z of the blocks in the corners, one after the other. All sides run along x or z
     */
    static @NotNull List<Shape.Corner> ofBlocks(@NotNull List<int[]> blocks) {
        List<int[]> corners = withoutStraight(blocks);
        int count = corners.size();
        int turn = isClockwise(corners) ? 1 : -1;
        List<Shape.Corner> outline = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int[] before = corners.get((i + count - 1) % count);
            int[] here = corners.get(i);
            int[] after = corners.get((i + 1) % count);
            // Outside lies to one side of the way along the edge, for the side that ends here and the one that begins
            double x = turn * (Integer.signum(here[1] - before[1]) + Integer.signum(after[1] - here[1])) / 2.0;
            double z = -turn * (Integer.signum(here[0] - before[0]) + Integer.signum(after[0] - here[0])) / 2.0;
            outline.add(new Shape.Corner(here[0] + .5 + x, here[1] + .5 + z));
        }
        return outline;
    }

    /** The number of blocks inside. */
    static long area(@NotNull List<Shape.Corner> corners) {
        double twice = 0;
        for (int i = 0; i < corners.size(); i++) {
            Shape.Corner here = corners.get(i);
            Shape.Corner after = corners.get((i + 1) % corners.size());
            twice += here.x() * after.z() - after.x() * here.z();
        }
        return Math.round(Math.abs(twice) / 2);
    }

    /** Leaves out blocks in the middle of a side, and those that are there twice. */
    private static @NotNull List<int[]> withoutStraight(@NotNull List<int[]> blocks) {
        List<int[]> corners = new ArrayList<>();
        int count = blocks.size();
        for (int i = 0; i < count; i++) {
            int[] here = blocks.get(i);
            int[] after = blocks.get((i + 1) % count);
            if (here[0] == after[0] && here[1] == after[1]) {
                continue;
            }
            int[] before = corners.isEmpty() ? lastOther(blocks, here) : corners.getLast();
            if ((before[0] != here[0] || here[0] != after[0]) && (before[1] != here[1] || here[1] != after[1])) {
                corners.add(here);
            }
        }
        return corners;
    }

    private static int @NotNull [] lastOther(@NotNull List<int[]> blocks, int @NotNull [] than) {
        return blocks.reversed().stream().filter(block -> block[0] != than[0] || block[1] != than[1]).findFirst()
                .orElse(than);
    }

    /** As seen on the map, where z grows downwards. */
    private static boolean isClockwise(@NotNull List<int[]> corners) {
        long twice = 0;
        for (int i = 0; i < corners.size(); i++) {
            int[] here = corners.get(i);
            int[] after = corners.get((i + 1) % corners.size());
            twice += (long) here[0] * after[1] - (long) after[0] * here[1];
        }
        return twice > 0;
    }
}
