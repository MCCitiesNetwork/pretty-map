package com.minecraftcitiesnetwork.prettymap.city;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Writes down which props can be seen in a patch, in pieces as large as those of blocks. */
public final class PropWriter {

    /** Their files lie beside those of the levels, as if they were one more. */
    public static final int LEVEL = 7;

    private static final int ACROSS = Patch.SIZE / Piece.CELLS;
    private static final int HEAD = 8;
    private static final int BYTES = (3 + Prop.TURN + 2) * 4;
    private static final int LIGHTEST = 6;
    /** How far to each side to look for light, in blocks. */
    private static final int REACH = 2;
    /** A place and those next to it, the ones above and below first. */
    private static final int[][] AROUND = {{0, 0, 0}, {0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    /** Any order will do, as long as the same props always give the same file. */
    private static final Comparator<Seen> ORDER = Comparator.comparing(Seen::isInside)
            .thenComparingInt(seen -> seen.prop.model()).thenComparingDouble(seen -> seen.prop.x())
            .thenComparingDouble(seen -> seen.prop.y()).thenComparingDouble(seen -> seen.prop.z())
            .thenComparing(seen -> seen.prop.turn(), Arrays::compare);

    private final Looks looks;
    private final int wall;

    private record Seen(@NotNull Prop prop, boolean isInside, float light) {
    }

    public PropWriter(@NotNull Looks looks) {
        this.looks = looks;
        this.wall = looks.numberOf(PatchBuilder.WALL);
    }

    /**
     * Returns all pieces of the patch, also those without any prop.
     *
     * @param view  how the patch was drawn last: what nobody can see there is left out here as well
     * @param props those in the chunks of the patch
     */
    public @NotNull List<Piece> write(@NotNull PatchView view, @NotNull Collection<Prop> props) {
        List<List<Seen>> places = new ArrayList<>();
        for (int i = 0; i < ACROSS * ACROSS; i++) {
            places.add(new ArrayList<>());
        }
        for (Prop prop : props) {
            double x = prop.x() - view.patchX * (double) Patch.SIZE;
            double z = prop.z() - view.patchZ * (double) Patch.SIZE;
            Seen seen = look(view, prop, (int) Math.floor(x) + PatchBuilder.MARGIN,
                    (int) Math.floor(prop.y()) - PatchBuilder.BOTTOM, (int) Math.floor(z) + PatchBuilder.MARGIN);
            if (seen != null) {
                // Its middle may lie a little beyond the edge
                int column = (int) Math.clamp(x, 0, Patch.SIZE - 1) / Piece.CELLS;
                places.get((int) Math.clamp(z, 0, Patch.SIZE - 1) / Piece.CELLS * ACROSS + column).add(seen);
            }
        }
        List<Piece> pieces = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            int x = view.patchX * ACROSS + i % ACROSS;
            int z = view.patchZ * ACROSS + i / ACROSS;
            pieces.add(new Piece(LEVEL, x, z, places.get(i).isEmpty() ? null : content(places.get(i), x, z)));
        }
        return pieces;
    }

    /**
     * The head of a player, as the block there holds it. Null when there is no such block, or none that anybody can see.
     *
     * @param number of its skin
     * @param x      where the block is, as the next two
     */
    public @Nullable Prop head(@NotNull PatchView view, int number, int x, int y, int z) {
        int column = x - view.patchX * Patch.SIZE + PatchBuilder.MARGIN;
        int row = z - view.patchZ * Patch.SIZE + PatchBuilder.MARGIN;
        int kind = isInView(column, y - PatchBuilder.BOTTOM, row) ? view.blocks.at(column, y - PatchBuilder.BOTTOM, row) : Looks.HIDDEN;
        float[] head = kind >= Looks.ROOM ? null : this.looks.head(kind);
        return head == null ? null : new Prop(Prop.head(number), x + (double) head[0], y + (double) head[1], z + (double) head[2],
                Arrays.copyOfRange(head, 3, head.length));
    }

    /** Null when nobody can see it. Its middle may lie in the floor or in a wall, so what is around counts as well. */
    private @Nullable Seen look(@NotNull PatchView view, @NotNull Prop prop, int x, int y, int z) {
        if (view.leftOut != null && isInView(x, y, z) && view.leftOut.get(z * PatchBuilder.WIDE + x)
                || view.sight.kind() == WorldKind.ROOFED && y >= view.sight.roof() - PatchBuilder.BOTTOM) {
            return null;
        }
        Seen otherwise = null;
        for (int[] step : AROUND) {
            int nextX = x + step[0];
            int nextY = y + step[1];
            int nextZ = z + step[2];
            int cell = isInView(nextX, nextY, nextZ) ? view.blocks.at(nextX, nextY, nextZ) : Looks.HIDDEN;
            // Where no light gets the map closes caves with a wall
            if (cell == Looks.HIDDEN || cell == this.wall) {
                continue;
            }
            Seen seen = new Seen(prop, cell == Looks.ROOM, light(view, nextX, nextY, nextZ));
            // The block of a head itself says nothing about whether it stands in a room
            if (!throwsShade(cell) && !(prop.isHead() && step == AROUND[0])) {
                return seen;
            }
            otherwise = otherwise == null ? seen : otherwise;
        }
        return otherwise;
    }

    /** With room for the places around it that {@link #light} looks at. */
    private static boolean isInView(int x, int y, int z) {
        return y >= 0 && x >= REACH && z >= REACH && x < PatchBuilder.WIDE - REACH && z < PatchBuilder.WIDE - REACH;
    }

    private static @NotNull ByteBuffer content(@NotNull List<Seen> all, int pieceX, int pieceZ) {
        all.sort(ORDER);
        ByteBuffer out = ByteBuffer.allocate(HEAD + all.size() * BYTES).order(ByteOrder.LITTLE_ENDIAN);
        int inside = (int) all.stream().filter(Seen::isInside).count();
        out.putInt(all.size() - inside).putInt(inside);
        for (Seen seen : all) {
            Prop prop = seen.prop;
            out.putFloat((float) (prop.x() - pieceX * (double) Piece.CELLS));
            out.putFloat((float) (prop.y() - PatchBuilder.BOTTOM));
            out.putFloat((float) (prop.z() - pieceZ * (double) Piece.CELLS));
            for (float number : prop.turn()) {
                out.putFloat(number);
            }
            out.putInt(prop.model()).putFloat(seen.light);
        }
        return out.rewind();
    }

    /** From 0 (dark) to 1 (open), in the same way as the page finds the light of blocks. */
    private float light(@NotNull PatchView view, int x, int y, int z) {
        int light = (seesSky(view, x, y, z) ? 2 : 0) + (seesSky(view, x - REACH, y, z) ? 1 : 0)
                + (seesSky(view, x + REACH, y, z) ? 1 : 0) + (seesSky(view, x, y, z - REACH) ? 1 : 0)
                + (seesSky(view, x, y, z + REACH) ? 1 : 0);
        return light / (float) LIGHTEST;
    }

    private boolean seesSky(@NotNull PatchView view, int x, int y, int z) {
        return view.blocks.top(x, z, this::throwsShade) <= y;
    }

    private boolean throwsShade(int kind) {
        return kind < Looks.ROOM && !this.looks.isWater(kind) && this.looks.fill(kind) >= 1;
    }
}
