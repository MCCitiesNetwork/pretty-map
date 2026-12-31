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

    /**
     * A sign in the world.
     *
     * @param stand as {@link SeenSigns.Sign} has it
     * @param glow  which sides glow: {@link SeenSigns#FRONT_GLOWS} and {@link SeenSigns#BACK_GLOWS}, or their sum
     */
    public record Sign(int x, int y, int z, int stand, int glow) {
    }

    private record Seen(@NotNull Prop prop, boolean isInside, float light) {
    }

    private record SeenSign(@NotNull Sign sign, boolean isInside, float light) {
    }

    /** Signs that stand close to each other come together, as pages get the pictures of several in one file. */
    private static final Comparator<SeenSign> ORDER_OF_SIGNS = Comparator.comparing(SeenSign::isInside).thenComparingInt(seen -> seen.sign.z >> 4)
            .thenComparingInt(seen -> seen.sign.x >> 4).thenComparingInt(seen -> seen.sign.y).thenComparingInt(seen -> seen.sign.z).thenComparingInt(seen -> seen.sign.x);

    public PropWriter(@NotNull Looks looks) {
        this.looks = looks;
        this.wall = looks.numberOf(PatchBuilder.WALL);
    }

    /**
     * Returns all pieces of the patch, also those without any prop.
     *
     * @param view  how the patch was drawn last: what nobody can see there is left out here as well
     * @param props those in the chunks of the patch
     * @param signs the same
     * @param texts for each piece, row by row, a number as {@link SeenSigns#texts} has it
     */
    public @NotNull List<Piece> write(@NotNull PatchView view, @NotNull Collection<Prop> props, @NotNull Collection<Sign> signs, long @NotNull [] texts) {
        List<List<Seen>> places = new ArrayList<>();
        for (int i = 0; i < ACROSS * ACROSS; i++) {
            places.add(new ArrayList<>());
        }
        List<List<SeenSign>> signPlaces = signs(view, signs);
        for (Prop prop : props) {
            double x = prop.x() - view.patchX * (double) Patch.SIZE;
            double z = prop.z() - view.patchZ * (double) Patch.SIZE;
            Spot spot = look(view, prop.isPartOfBlock(), (int) Math.floor(x) + PatchBuilder.MARGIN,
                    (int) Math.floor(prop.y()) - PatchBuilder.BOTTOM, (int) Math.floor(z) + PatchBuilder.MARGIN);
            if (spot != null) {
                // Its middle may lie a little beyond the edge
                int column = (int) Math.clamp(x, 0, Patch.SIZE - 1) / Piece.CELLS;
                places.get((int) Math.clamp(z, 0, Patch.SIZE - 1) / Piece.CELLS * ACROSS + column).add(new Seen(prop, spot.isInside, spot.light));
            }
        }
        List<Piece> pieces = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            int x = view.patchX * ACROSS + i % ACROSS;
            int z = view.patchZ * ACROSS + i / ACROSS;
            pieces.add(new Piece(LEVEL, x, z, places.get(i).isEmpty() && signPlaces.get(i).isEmpty() ? null : content(places.get(i), signPlaces.get(i).isEmpty() ? null : seen(signPlaces.get(i), texts[i]), x, z)));
        }
        return pieces;
    }

    private @NotNull List<List<SeenSign>> signs(@NotNull PatchView view, @NotNull Collection<Sign> signs) {
        List<List<SeenSign>> places = new ArrayList<>();
        for (int i = 0; i < ACROSS * ACROSS; i++) {
            places.add(new ArrayList<>());
        }
        for (Sign sign : signs) {
            int x = sign.x - view.patchX * Patch.SIZE;
            int z = sign.z - view.patchZ * Patch.SIZE;
            Spot spot = look(view, true, x + PatchBuilder.MARGIN, sign.y - PatchBuilder.BOTTOM, z + PatchBuilder.MARGIN);
            if (spot != null) {
                places.get(z / Piece.CELLS * ACROSS + x / Piece.CELLS).add(new SeenSign(sign, spot.isInside, spot.light));
            }
        }
        return places;
    }

    /** How the sign there stands, as {@link SeenSigns.Sign} has it. -1 when there is none, or nobody can see the block. */
    public int signAt(@NotNull PatchView view, int x, int y, int z) {
        int kind = kindAt(view, x, y, z);
        return kind >= Looks.ROOM ? -1 : this.looks.sign(kind);
    }

    private static int kindAt(@NotNull PatchView view, int x, int y, int z) {
        int column = x - view.patchX * Patch.SIZE + PatchBuilder.MARGIN;
        int row = z - view.patchZ * Patch.SIZE + PatchBuilder.MARGIN;
        return isInView(column, y - PatchBuilder.BOTTOM, row) ? view.blocks.at(column, y - PatchBuilder.BOTTOM, row) : Looks.HIDDEN;
    }

    /** How the part of the block there stands that has a look of its own. Null when it has none, or nobody can see the block. */
    public Looks.@Nullable Stand standAt(@NotNull PatchView view, int x, int y, int z) {
        int kind = kindAt(view, x, y, z);
        return kind >= Looks.ROOM ? null : this.looks.stand(kind);
    }

    /** Whether something stands in a room, and how light it is there. */
    private record Spot(boolean isInside, float light) {
    }

    /** Null when nobody can see it. Its middle may lie in the floor or in a wall, so what is around counts as well. */
    private @Nullable Spot look(@NotNull PatchView view, boolean isPartOfBlock, int x, int y, int z) {
        if (view.leftOut != null && isInView(x, y, z) && view.leftOut.get(z * PatchBuilder.WIDE + x)
                || view.sight.kind() == WorldKind.ROOFED && y >= view.sight.roof() - PatchBuilder.BOTTOM) {
            return null;
        }
        Spot otherwise = null;
        for (int[] step : AROUND) {
            int nextX = x + step[0];
            int nextY = y + step[1];
            int nextZ = z + step[2];
            int cell = isInView(nextX, nextY, nextZ) ? view.blocks.at(nextX, nextY, nextZ) : Looks.HIDDEN;
            // Where no light gets the map closes caves with a wall
            if (cell == Looks.HIDDEN || cell == this.wall) {
                continue;
            }
            Spot seen = new Spot(cell == Looks.ROOM, light(view, nextX, nextY, nextZ));
            // The block itself says nothing about whether it stands in a room
            if (!throwsShade(cell) && !(isPartOfBlock && step == AROUND[0])) {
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

    /** How long the part of a piece is that has its props. */
    static int bytesOfProps(@NotNull ByteBuffer piece) {
        return HEAD + (piece.getInt(piece.position()) + piece.getInt(piece.position() + Integer.BYTES)) * BYTES;
    }

    /** What each prop of a piece has for a model. */
    public static @NotNull List<Integer> modelsIn(@NotNull ByteBuffer piece) {
        List<Integer> all = new ArrayList<>();
        for (int at = HEAD + (3 + Prop.TURN) * 4; at < bytesOfProps(piece); at += BYTES) {
            all.add(piece.getInt(piece.position() + at));
        }
        return all;
    }

    private static @NotNull ByteBuffer content(@NotNull List<Seen> all, @Nullable SeenSigns behind, int pieceX, int pieceZ) {
        all.sort(ORDER);
        ByteBuffer out = ByteBuffer.allocate(HEAD + all.size() * BYTES + (behind == null ? 0 : behind.bytes())).order(ByteOrder.LITTLE_ENDIAN);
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
        if (behind != null) {
            behind.write(out);
        }
        return out.rewind();
    }

    private static @NotNull SeenSigns seen(@NotNull List<SeenSign> signs, long texts) {
        signs.sort(ORDER_OF_SIGNS);
        List<SeenSigns.Sign> all = signs.stream().map(seen -> new SeenSigns.Sign(Math.floorMod(seen.sign.x, Piece.CELLS), seen.sign.y - PatchBuilder.BOTTOM,
                Math.floorMod(seen.sign.z, Piece.CELLS), seen.sign.stand, Math.round(seen.light * LIGHTEST) + seen.sign.glow)).toList();
        return new SeenSigns(all, (int) signs.stream().filter(seen -> !seen.isInside).count(), texts);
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
