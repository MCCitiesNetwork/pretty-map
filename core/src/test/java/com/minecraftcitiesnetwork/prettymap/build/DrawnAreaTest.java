package com.minecraftcitiesnetwork.prettymap.build;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DrawnAreaTest {

    @TempDir
    private Path folder;

    private static @NotNull MapArea area(int radius, int radiusZ) {
        return new MapArea(100, -200, radius, radiusZ, 63);
    }

    @Test
    void aMapThatEndedWhereNoneCouldGoFartherWasCut() {
        Assertions.assertTrue(DrawnArea.wasCut(area(40_000, 0), area(60_000, 0)));
        Assertions.assertTrue(DrawnArea.wasCut(area(30_000, 0), area(60_000, 0)), "by version 0.1.4");
        Assertions.assertTrue(DrawnArea.wasCut(area(3000, 40_000), area(3000, 50_000)));
        Assertions.assertFalse(DrawnArea.wasCut(area(40_000, 0), area(40_000, 0)));
        Assertions.assertFalse(DrawnArea.wasCut(area(40_000, 0), area(5000, 0)));
        Assertions.assertFalse(DrawnArea.wasCut(area(5000, 0), area(60_000, 0)), "somebody has just asked for that");
    }

    @Test
    void mapsFromBeforeAreasWereWrittenDownHadThatOfTheirSettings() throws IOException {
        Assertions.assertNull(DrawnArea.before(this.folder, area(60_000, 0)), "nothing is drawn");
        Files.createFile(this.folder.resolve("chunks.gz"));
        Assertions.assertEquals(area(30_000, 0), DrawnArea.before(this.folder, area(60_000, 0)));
        Assertions.assertEquals(area(5000, 30_000), DrawnArea.before(this.folder, area(5000, 31_000)));
        Assertions.assertEquals(area(5000, 0), DrawnArea.before(this.folder, area(5000, 0)));
        Files.writeString(this.folder.resolve("area.txt"), "100 -200 40000 0\nland\n");
        Assertions.assertEquals(area(40_000, 0), DrawnArea.before(this.folder, area(60_000, 0)));
    }
}
