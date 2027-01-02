package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The colours of the biomes of a patch and its surroundings, one for each 4 x 4 blocks. In between they run into each
 * other, about as softly as in the game. The page mixes them in the same way.
 */
final class BiomeMap {

    /** So many blocks wide is the place of one biome. */
    static final int CELL = 16 / Biomes.WIDE;
    /** So many blocks away a biome can make a difference: to the middle of the next place. */
    static final int REACH = CELL;
    private static final int WIDE = PatchBuilder.WIDE / CELL;
    /** What a piece holds: its own, and one more on each side. */
    static final int PIECE = Piece.CELLS / CELL + 2;

    private final BiomeColours[] colours = new BiomeColours[WIDE * WIDE];
    private final BiomeColours usual;
    private Bounds changed = new Bounds();

    /** @param usual what a page takes when a piece says nothing */
    BiomeMap(@NotNull BiomeColours usual) {
        this.usual = usual;
        Arrays.fill(this.colours, usual);
    }

    void put(int x, int z, @NotNull BiomeColours colours) {
        if (!this.colours[z * WIDE + x].equals(colours)) {
            this.colours[z * WIDE + x] = colours;
            this.changed.add(x, z);
        }
    }

    /** All blocks that look different since this was asked before. Null: there are none. */
    @Nullable Box takeChanged() {
        Bounds last = this.changed;
        this.changed = new Bounds();
        if (last.isEmpty()) {
            return null;
        }
        Box box = last.box();
        return new Box(box.x() * CELL, box.z() * CELL, box.wide() * CELL, box.deep() * CELL).grow(REACH).in(PatchBuilder.ALL);
    }

    /** The colours that all 4 x 4 blocks of a place have, or null when they differ. */
    @Nullable BiomeColours ofPlace(int x, int z) {
        BiomeColours own = this.colours[z * WIDE + x];
        for (int nextZ = Math.max(0, z - 1); nextZ <= Math.min(WIDE - 1, z + 1); nextZ++) {
            for (int nextX = Math.max(0, x - 1); nextX <= Math.min(WIDE - 1, x + 1); nextX++) {
                if (!this.colours[nextZ * WIDE + nextX].equals(own)) {
                    return null;
                }
            }
        }
        return own;
    }

    /** The colours of one column of blocks, between the middles of the four places around it. */
    @NotNull BiomeColours ofColumn(int x, int z) {
        // In eighths of a place
        int fromX = Math.max(0, 2 * x + 1 - CELL);
        int fromZ = Math.max(0, 2 * z + 1 - CELL);
        int west = fromX / (2 * CELL);
        int north = fromZ / (2 * CELL);
        int east = Math.min(WIDE - 1, west + 1);
        int south = Math.min(WIDE - 1, north + 1);
        int shareX = fromX % (2 * CELL);
        int shareZ = fromZ % (2 * CELL);
        BiomeColours a = this.colours[north * WIDE + west];
        BiomeColours b = this.colours[north * WIDE + east];
        BiomeColours c = this.colours[south * WIDE + west];
        BiomeColours d = this.colours[south * WIDE + east];
        return new BiomeColours(mix(a.grass(), b.grass(), c.grass(), d.grass(), shareX, shareZ),
                mix(a.leaves(), b.leaves(), c.leaves(), d.leaves(), shareX, shareZ),
                mix(a.water(), b.water(), c.water(), d.water(), shareX, shareZ));
    }

    private static int mix(int a, int b, int c, int d, int shareX, int shareZ) {
        int whole = 2 * CELL;
        int mixed = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            int north = (a >> shift & 255) * (whole - shareX) + (b >> shift & 255) * shareX;
            int south = (c >> shift & 255) * (whole - shareX) + (d >> shift & 255) * shareX;
            mixed |= (north * (whole - shareZ) + south * shareZ + whole * whole / 2) / (whole * whole) << shift;
        }
        return mixed;
    }

    /**
     * The colours of a piece of blocks, as {@code docs/map-format.md} describes them. Empty when all are the usual ones.
     *
     * @param x and z say which piece of the patch it is
     */
    byte @NotNull [] ofPiece(int x, int z) {
        List<BiomeColours> met = new ArrayList<>();
        int[] places = new int[PIECE * PIECE];
        int west = (PatchBuilder.MARGIN + x * Piece.CELLS) / CELL - 1;
        int north = (PatchBuilder.MARGIN + z * Piece.CELLS) / CELL - 1;
        for (int i = 0; i < places.length; i++) {
            BiomeColours colours = this.colours[(north + i / PIECE) * WIDE + west + i % PIECE];
            // Nearly always the first
            places[i] = met.indexOf(colours);
            if (places[i] < 0) {
                places[i] = met.size();
                met.add(colours);
            }
        }
        return met.size() == 1 && met.getFirst().equals(this.usual) ? new byte[0] : write(met, places);
    }

    private static byte @NotNull [] write(@NotNull List<BiomeColours> met, int @NotNull [] places) {
        Numbers out = new Numbers(9 * met.size() + 4 * places.length);
        out.add(met.size());
        for (BiomeColours colours : met) {
            for (int paint = BiomeColours.GRASS; paint <= BiomeColours.WATER; paint++) {
                out.addColour(colours.of(paint));
            }
        }
        int expected = 0;
        for (int i = 0; met.size() > 1 && i < places.length; i++) {
            if (places[i] == guess(places, i)) {
                expected++;
            } else {
                out.add(expected);
                out.add(places[i]);
                expected = 0;
            }
        }
        return out.bytes();
    }

    /** What a place most likely has: borders run on. */
    private static int guess(int @NotNull [] places, int i) {
        if (i < PIECE) {
            return i == 0 ? 0 : places[i - 1];
        }
        int north = places[i - PIECE];
        if (i % PIECE == 0) {
            return north;
        }
        return north == places[i - PIECE - 1] ? places[i - 1] : north;
    }

    /** Bytes one after the other. Numbers have seven bits per byte, the lowest first; the eighth says that more follow. */
    private static final class Numbers {

        private final byte[] room;
        private int used;

        private Numbers(int most) {
            this.room = new byte[most + 2];
        }

        private void add(int number) {
            int left = number;
            while (left > 127) {
                this.room[this.used++] = (byte) (left | 128);
                left >>= 7;
            }
            this.room[this.used++] = (byte) left;
        }

        private void addColour(int colour) {
            for (int shift = 16; shift >= 0; shift -= 8) {
                this.room[this.used++] = (byte) (colour >> shift);
            }
        }

        private byte @NotNull [] bytes() {
            return Arrays.copyOf(this.room, this.used);
        }
    }

    static int bytes() {
        return WIDE * WIDE * Integer.BYTES;
    }
}
