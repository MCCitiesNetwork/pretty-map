package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** 16 x 16 x 16 blocks: the kinds of block in it, which kind stands where (none when there is only one), and the biomes. */
public record ChunkSection(int y, @NotNull String @NotNull [] kinds, long @Nullable [] data, @NotNull Biomes biomes) {

    private static final int BLOCKS = 4096;
    private static final long MIX = 0x9e3779b97f4a7c15L;

    public ChunkSection {
        boolean isCopy = false;
        for (int i = 0; i < kinds.length; i++) {
            String seen = Unseen.kind(kinds[i]).name();
            if (!seen.equals(kinds[i])) {
                kinds = isCopy ? kinds : kinds.clone();
                isCopy = true;
                kinds[i] = seen;
            }
        }
    }

    public ChunkSection(int y, @NotNull String @NotNull [] kinds, long @Nullable [] data) {
        this(y, kinds, data, Biomes.PLAINS);
    }

    /** Writes what stands for each block's kind, in the order x, z, y. */
    public void unpack(int @NotNull [] into, int @NotNull [] forKinds) {
        if (this.data == null) {
            Arrays.fill(into, 0, BLOCKS, forKinds[0]);
            return;
        }
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(this.kinds.length - 1));
        int perLong = 64 / bits;
        int mask = (1 << bits) - 1;
        int at = 0;
        for (long packed : this.data) {
            for (int i = 0; i < perLong && at < BLOCKS; i++, at++) {
                into[at] = forKinds[(int) (packed >>> i * bits) & mask];
            }
        }
    }

    /**
     * Changes when a block or a biome in the section changes. {@link Arrays#hashCode(long[])} would not do: it adds both halves of
     * a number up, so a row of equal blocks can become another one without a trace.
     */
    public int fingerprint() {
        for (String kind : this.kinds) {
            if (Unseen.kind(kind).mayVary()) {
                return fingerprintOfBlocks();
            }
        }
        long sum = (Arrays.hashCode(this.kinds) * 31L + this.y ^ this.biomes.fingerprint()) * MIX;
        if (this.data != null) {
            for (long packed : this.data) {
                sum = (sum ^ packed) * MIX;
                sum ^= sum >>> 32;
            }
        }
        // The upper half, which every bit has a say in. The lower one would miss changes at the very end
        return (int) (sum * MIX >>> 32);
    }

    /** The same kind can be in the list twice, once for each way it is without being seen. So the numbers say nothing here. */
    private int fingerprintOfBlocks() {
        int[] codes = Arrays.stream(this.kinds).mapToInt(String::hashCode).toArray();
        // Goes through them as unpack does. Most sections of every chunk that is read come here, too many to lay their blocks out for this
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(this.kinds.length - 1));
        int perLong = 64 / bits;
        int mask = (1 << bits) - 1;
        long sum = (this.y ^ this.biomes.fingerprint()) * MIX;
        int at = 0;
        for (long packed : this.data == null ? new long[Math.ceilDiv(BLOCKS, perLong)] : this.data) {
            for (int i = 0; i < perLong && at < BLOCKS; i++, at++) {
                sum = (sum ^ codes[(int) (packed >>> i * bits) & mask]) * MIX;
                sum ^= sum >>> 32;
            }
        }
        return (int) (sum * MIX >>> 32);
    }
}
