package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiskUseTest {

    @TempDir
    private Path folder;

    @Test
    void everyFileTakesWholeBlocks() throws IOException {
        Files.write(this.folder.resolve("a"), new byte[1]);
        Files.write(this.folder.resolve("empty"), new byte[0]);
        Files.write(Files.createDirectories(this.folder.resolve("0/deep")).resolve("b"), new byte[4097]);
        Assertions.assertEquals(3 * 4096, DiskUse.of(this.folder));
    }

    @Test
    void ofManyFilesOnlySomeAreAsked() throws IOException {
        for (int i = 0; i < 500; i++) {
            Files.write(this.folder.resolve("f" + i), new byte[5000]);
        }
        Assertions.assertEquals(500 * 8192, DiskUse.of(this.folder, 52), 64 * 8192);
    }
}
