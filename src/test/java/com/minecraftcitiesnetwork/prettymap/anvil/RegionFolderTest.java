package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RegionFolderTest {

    @TempDir
    private Path folder;

    @Test
    void blocksComeBackWithTheirPropertiesInOrder() throws IOException {
        TestWorld.write(this.folder, 7, "minecraft:stone", "minecraft:oak_log");
        List<ChunkSection> sections = new RegionFolder(this.folder).chunk(31, 5);
        Assertions.assertNotNull(sections);
        ChunkSection section = sections.getFirst();
        Assertions.assertEquals(4, section.y());
        Assertions.assertArrayEquals(new String[] {"minecraft:stone[a=1,b=2]", "minecraft:oak_log[a=1,b=2]"},
                section.kinds());
        int[] kinds = new int[4096];
        section.unpack(kinds, IntStream.range(0, section.kinds().length).toArray());
        Assertions.assertEquals(1, kinds[0]);
        Assertions.assertEquals(0, kinds[1]);
    }

    @Test
    void everyWayOfPackingGivesTheSameBlocks() throws IOException {
        for (int packing = 1; packing <= 4; packing++) {
            TestWorld.write(this.folder, 7, "minecraft:stone", "minecraft:oak_log", packing);
            List<ChunkSection> sections = new RegionFolder(this.folder).chunk(3, 3);
            Assertions.assertNotNull(sections);
            int[] kinds = new int[4096];
            sections.getFirst().unpack(kinds, IntStream.range(0, sections.getFirst().kinds().length).toArray());
            Assertions.assertEquals(1, kinds[0], "packing " + packing);
            Assertions.assertEquals("minecraft:stone[a=1,b=2]", sections.getFirst().kinds()[0]);
        }
    }

    /** Somebody may give a region file the name of another one. The server puts what it knows of blocks where the chunk is then, so nothing else would match. */
    @Test
    void blocksOfACopiedFileStandInTheCopy() throws IOException {
        ChunkPlace chunk = new ChunkPlace(5, 7);
        TestWorld.writeWithDetails(this.folder, place -> 7, Map.of(chunk, List.of(new ChunkSection(4, new String[] {"minecraft:stone"}, null))),
                Map.of(chunk, List.of(new BlockDetail(83, 70, 127, "player:Steve"))));
        Files.copy(this.folder.resolve("r.0.0.mca"), this.folder.resolve("r.-1.1.mca"));
        RegionFolder regions = new RegionFolder(this.folder);
        Assertions.assertEquals(List.of(new BlockDetail(83, 70, 127, "player:Steve")), regions.details(5, 7, Set.of(BlockDetail.Kind.HEAD)));
        List<BlockDetail> copy = List.of(new BlockDetail(83 - 512, 70, 127 + 512, "player:Steve"));
        Assertions.assertEquals(copy, regions.details(5 - 32, 7 + 32, Set.of(BlockDetail.Kind.HEAD)));
        Assertions.assertEquals(copy, regions.detailedChunk(5 - 32, 7 + 32, Set.of(BlockDetail.Kind.HEAD), null).details());
    }

    @Test
    void landThatWasNeverSavedIsNull() throws IOException {
        TestWorld.write(this.folder, 7, "a", "b");
        RegionFolder regions = new RegionFolder(this.folder);
        Assertions.assertNull(regions.chunk(40, 0));
        Assertions.assertNull(regions.savedAt(1, 0));
    }

    @Test
    void theTimeOfSavingIsKnown() throws IOException {
        TestWorld.write(this.folder, 7, "a", "b");
        int[] times = new RegionFolder(this.folder).savedAt(0, 0);
        Assertions.assertNotNull(times);
        Assertions.assertEquals(7, times[1023]);
    }

    @Test
    void aChunkSavedWithoutATimeIsThere() throws IOException {
        TestWorld.write(this.folder, 0, List.of(new ChunkPlace(3, 4)), chunk -> List.of());
        int[] times = new RegionFolder(this.folder).savedAt(0, 0);
        Assertions.assertNotNull(times);
        Assertions.assertNotEquals(0, times[4 * 32 + 3]);
        Assertions.assertEquals(0, times[0], "never saved");
    }

    @Test
    void aDamagedChunkIsAnErrorAndNotAnEmptyPlace() throws IOException {
        TestWorld.write(this.folder, 7, "a", "b");
        Path file = this.folder.resolve("r.0.0.mca");
        byte @NotNull [] bytes = Files.readAllBytes(file);
        Arrays.fill(bytes, 2 * 4096 + 8, 2 * 4096 + 40, (byte) 99);
        Files.write(file, bytes);
        Assertions.assertThrows(IOException.class, () -> new RegionFolder(this.folder).chunk(0, 0));
    }

    @Test
    void aWholeRowOfOtherBlocksIsNoticed() {
        String[] kinds = {"stone", "bricks"};
        long[] data = new long[256];
        int before = new ChunkSection(0, kinds, data).fingerprint();
        data[7] = 0x1111111111111111L;
        Assertions.assertNotEquals(before, new ChunkSection(0, kinds, data).fingerprint());
    }
}
