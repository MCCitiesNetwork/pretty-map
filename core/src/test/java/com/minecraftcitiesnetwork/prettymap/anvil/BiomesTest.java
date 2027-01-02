package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BiomesTest {

    private static final int CELLS = 64;

    private static String[] cells(int kinds) {
        Random random = new Random(kinds);
        return random.ints(CELLS, 0, kinds).mapToObj(kind -> "test:biome" + kind).toArray(String[]::new);
    }

    @Test
    void chunksKeepTheirBiomes(@TempDir Path folder) throws IOException {
        String[] blocks = {"minecraft:stone"};
        List<ChunkSection> sections = new ArrayList<>();
        // Numbers of 1 to 4 bits, and none at all
        for (int kinds : new int[] {1, 2, 3, 5, 9}) {
            sections.add(new ChunkSection(sections.size(), blocks, null, Biomes.of(cells(kinds))));
        }
        TestWorld.write(folder, 1, List.of(new ChunkPlace(3, 4)), chunk -> sections);
        List<ChunkSection> read = new RegionFolder(folder).chunk(3, 4);
        Assertions.assertNotNull(read);
        int section = 0;
        for (int kinds : new int[] {1, 2, 3, 5, 9}) {
            String[] cells = cells(kinds);
            for (int i = 0; i < CELLS; i++) {
                Assertions.assertEquals(cells[i], read.get(section).biomes().at(i & 3, i >> 4, i >> 2 & 3));
            }
            section++;
        }
    }

    @Test
    void everySingleBiomeChangesTheFingerprint() {
        String[] blocks = {"minecraft:air", "minecraft:cactus"};
        for (long[] data : new long[][] {null, new long[256]}) {
            Set<Integer> known = new HashSet<>();
            String[] cells = cells(3);
            known.add(new ChunkSection(2, blocks, data, Biomes.of(cells)).fingerprint());
            for (int i = 0; i < CELLS; i++) {
                String before = cells[i];
                cells[i] = "test:other";
                Assertions.assertTrue(known.add(new ChunkSection(2, blocks, data, Biomes.of(cells)).fingerprint()));
                cells[i] = before;
            }
        }
    }
}
