package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Puts single blocks together as Minecraft does when it saves a section, so that both can be compared. Minecraft may name
 * the kinds in another order when some came later: such a chunk counts as changed, and is drawn once more for nothing.
 */
final class SectionPacker {

    private static final int BLOCKS = 4096;

    private final Map<String, Integer> kinds = new LinkedHashMap<>();
    private final int[] numbers = new int[BLOCKS];
    private int size;

    /** The next block, in the order x, z, y. */
    void add(@NotNull String kind) {
        Integer known = this.kinds.putIfAbsent(kind, this.kinds.size());
        this.numbers[this.size++] = known == null ? this.kinds.size() - 1 : known;
    }

    /** Gives the section and starts anew. @param biomes those that are in it */
    @NotNull ChunkSection take(int y, @NotNull Biomes biomes) {
        String[] names = this.kinds.keySet().toArray(String[]::new);
        long[] data = null;
        if (names.length > 1) {
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(names.length - 1));
            int perLong = 64 / bits;
            data = new long[(BLOCKS + perLong - 1) / perLong];
            for (int i = 0; i < BLOCKS; i++) {
                data[i / perLong] |= (long) this.numbers[i] << i % perLong * bits;
            }
        }
        this.kinds.clear();
        Arrays.fill(this.numbers, 0);
        this.size = 0;
        return new ChunkSection(y, names, data, biomes);
    }
}
