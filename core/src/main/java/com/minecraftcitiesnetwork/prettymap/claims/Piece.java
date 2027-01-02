package com.minecraftcitiesnetwork.prettymap.claims;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Land that is joined along the sides of its squares. Squares that only meet in a corner are not joined. For modules.
 *
 * @param size    how many blocks wide a square is
 * @param outline the corners of the land, in blocks
 * @param holes   the outline of each gap in it
 */
public record Piece(@NotNull Blocks blocks, int size, @NotNull List<Shape.Corner> outline, @NotNull List<List<Shape.Corner>> holes) {

    /** The sides of a block, clockwise from the north, as the way along them: x and z. */
    private static final int[][] ALONG = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    /** From the north-western corner of a block to where each side ends. */
    private static final int[][] END = {{1, 0}, {1, 1}, {0, 1}, {0, 0}};
    private static final int SIDES = 4;

    /** All pieces of some land, the largest first. */
    public static @NotNull List<Piece> of(@NotNull Blocks land, int size) {
        List<Piece> pieces = new ArrayList<>();
        boolean[] isTaken = new boolean[land.count()];
        for (int i = 0; i < land.count(); i++) {
            if (!isTaken[i]) {
                add(pieces, joinedWith(land, i, isTaken), size);
            }
        }
        pieces.sort(Comparator.comparingInt((Piece piece) -> piece.blocks.count()).reversed());
        return pieces;
    }

    private static @NotNull Blocks joinedWith(@NotNull Blocks land, int first, boolean @NotNull [] isTaken) {
        int[] waiting = new int[land.count()];
        long[] joined = new long[land.count()];
        int count = 0;
        int last = 0;
        waiting[last++] = first;
        isTaken[first] = true;
        while (count < last) {
            long block = land.get(waiting[count]);
            joined[count++] = block;
            for (int[] way : ALONG) {
                int next = land.find(Blocks.x(block) + way[0], Blocks.z(block) + way[1]);
                if (next >= 0 && !isTaken[next]) {
                    isTaken[next] = true;
                    waiting[last++] = next;
                }
            }
        }
        return Blocks.of(Arrays.copyOf(joined, count));
    }

    /** @param joined blocks that are all joined */
    private static void add(@NotNull List<Piece> to, @NotNull Blocks joined, int size) {
        List<List<Shape.Corner>> rings = rings(joined, size);
        if (rings.stream().mapToInt(List::size).sum() <= Shape.MOST_CORNERS) {
            to.add(new Piece(joined, size, rings.getFirst(), rings.subList(1, rings.size())));
            return;
        }
        // Nobody can have a marker with so many corners. Half of the land has about half of them
        int half = joined.count() / 2;
        to.addAll(of(part(joined, 0, half), size));
        to.addAll(of(part(joined, half, joined.count()), size));
    }

    private static @NotNull Blocks part(@NotNull Blocks of, int from, int to) {
        long[] blocks = new long[to - from];
        Arrays.setAll(blocks, i -> of.get(from + i));
        return Blocks.of(blocks);
    }

    /** The outline, and then the gaps. The first block is the one farthest west, so its western side is part of the outline. */
    private static @NotNull List<List<Shape.Corner>> rings(@NotNull Blocks land, int size) {
        List<List<Shape.Corner>> rings = new ArrayList<>();
        boolean[] isDone = new boolean[land.count() * SIDES];
        for (int block = 0; block < land.count(); block++) {
            for (int side = SIDES - 1; side >= 0; side--) {
                if (!isDone[block * SIDES + side] && next(land, block, (side + SIDES - 1) % SIDES) < 0) {
                    rings.add(walk(land, block, side, size, isDone));
                }
            }
        }
        return Collections.unmodifiableList(rings);
    }

    /** The block that lies in the direction of a side, seen from another one, or less than 0. */
    private static int next(@NotNull Blocks land, int block, int side) {
        long from = land.get(block);
        return land.find(Blocks.x(from) + ALONG[side][0], Blocks.z(from) + ALONG[side][1]);
    }

    /** Goes along the edge, with the land on the right, until it is back. Where two blocks meet in a corner only, it stays with its own. */
    private static @NotNull List<Shape.Corner> walk(@NotNull Blocks land, int startBlock, int startSide, int size, boolean @NotNull [] isDone) {
        List<Shape.Corner> corners = new ArrayList<>();
        int block = startBlock;
        int side = startSide;
        do {
            isDone[block * SIDES + side] = true;
            long here = land.get(block);
            int ahead = next(land, block, side);
            int left = (side + SIDES - 1) % SIDES;
            int beside = ahead < 0 ? -1 : next(land, ahead, left);
            if (ahead >= 0 && beside < 0) {
                block = ahead;
                continue;
            }
            corners.add(new Shape.Corner((double) (Blocks.x(here) + END[side][0]) * size, (double) (Blocks.z(here) + END[side][1]) * size));
            if (ahead < 0) {
                side = (side + 1) % SIDES;
            } else {
                block = beside;
                side = left;
            }
        } while (block != startBlock || side != startSide);
        return List.copyOf(corners);
    }

    /** Stays the same while the first of its blocks does, so that pages hear nothing of the pieces that did not change. */
    public @NotNull String name() {
        return Blocks.x(this.blocks.get(0)) + "," + Blocks.z(this.blocks.get(0));
    }

    /** The middle of the square that is closest to the middle of the land. */
    public @NotNull Shape.Corner middle() {
        double x = 0;
        double z = 0;
        for (int i = 0; i < this.blocks.count(); i++) {
            x += Blocks.x(this.blocks.get(i));
            z += Blocks.z(this.blocks.get(i));
        }
        x /= this.blocks.count();
        z /= this.blocks.count();
        long best = this.blocks.get(0);
        double least = Double.MAX_VALUE;
        for (int i = 0; i < this.blocks.count(); i++) {
            long block = this.blocks.get(i);
            double away = Math.hypot(Blocks.x(block) - x, Blocks.z(block) - z);
            if (away < least) {
                least = away;
                best = block;
            }
        }
        return new Shape.Corner((Blocks.x(best) + .5) * this.size, (Blocks.z(best) + .5) * this.size);
    }

    public @NotNull Marker.Builder marker() {
        Marker.Builder marker = Marker.ground(this.outline);
        this.holes.forEach(marker::hole);
        return marker;
    }
}
