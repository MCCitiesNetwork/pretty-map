package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The biomes in a section, one for each 4 x 4 x 4 blocks: their names, and which of them is where (none when there is only one). */
public record Biomes(@NotNull String @NotNull [] names, long @Nullable [] data) {

    /** So many along each side of a section. */
    public static final int WIDE = 4;
    private static final int CELLS = WIDE * WIDE * WIDE;
    private static final long MIX = 0x9e3779b97f4a7c15L;
    /** What the game falls back on as well. */
    public static final Biomes PLAINS = new Biomes(new String[] {"minecraft:plains"}, null);

    /** Writes them down as Minecraft does. @param cells the names in the order x, z, y */
    public static @NotNull Biomes of(@NotNull String @NotNull [] cells) {
        List<String> names = Arrays.stream(cells).distinct().toList();
        if (names.size() == 1) {
            return new Biomes(new String[] {names.getFirst()}, null);
        }
        int bits = bits(names.size());
        int perLong = Long.SIZE / bits;
        long[] data = new long[Math.ceilDiv(CELLS, perLong)];
        for (int i = 0; i < CELLS; i++) {
            data[i / perLong] |= (long) names.indexOf(cells[i]) << i % perLong * bits;
        }
        return new Biomes(names.toArray(String[]::new), data);
    }

    private static int bits(int names) {
        return Integer.SIZE - Integer.numberOfLeadingZeros(names - 1);
    }

    /** The name of the biome in one of the 4 x 4 x 4 places. */
    public @NotNull String at(int x, int y, int z) {
        if (this.data == null) {
            return this.names[0];
        }
        int bits = bits(this.names.length);
        int perLong = Long.SIZE / bits;
        int at = (y * WIDE + z) * WIDE + x;
        return this.names[(int) (this.data[at / perLong] >>> at % perLong * bits) & (1 << bits) - 1];
    }

    long fingerprint() {
        long sum = Arrays.hashCode(this.names);
        for (int i = 0; this.data != null && i < this.data.length; i++) {
            sum = (sum ^ this.data[i]) * MIX;
            sum ^= sum >>> 32;
        }
        return sum;
    }
}
