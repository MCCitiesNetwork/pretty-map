package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WholeRegionsTest {

    @TempDir
    private Path folder;

    @Test
    void eachFileIsReadOnceUntilItIsCleared() {
        List<ChunkPlace> read = new ArrayList<>();
        WholeRegions.Reader reader = (x, z) -> {
            read.add(new ChunkPlace(x, z));
            throw new IOException("a broken disk");
        };
        WholeRegions whole = new WholeRegions();
        ChunkPlace here = new ChunkPlace(1, -2);
        ChunkPlace there = new ChunkPlace(3, 4);
        whole.bring(here, reader);
        whole.bring(there, reader);
        whole.bring(here, reader);
        Assertions.assertEquals(List.of(here, there), read);
        whole.clear();
        whole.bring(here, reader);
        Assertions.assertEquals(List.of(here, there, here), read);
    }

    @Test
    void allOfAFileIsRead() throws IOException {
        Files.write(this.folder.resolve("r.0.0.mca"), new byte[300_001]);
        try (RegionFolder regions = new RegionFolder(this.folder)) {
            Assertions.assertEquals(300_001, regions.readWhole(0, 0));
            Assertions.assertEquals(0, regions.readWhole(5, 5), "there is no such file");
        }
    }
}
