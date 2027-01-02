package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.city.BiomeColours;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BiomePaintsTest {

    @TempDir
    Path folder;

    private @NotNull BiomePaints paints(@NotNull Map<String, Climate> known) throws IOException {
        ShownBlocks pack = new ShownBlocks(this.folder);
        // How far from warm is red, and how far from wet is green
        pack.picture("colormap/grass", 256, 256, (x, y) -> 0xff000000 | x << 16 | y << 8);
        pack.picture("colormap/foliage", 256, 256, (x, y) -> 0xff0000ff | x << 16 | y << 8);
        Path file = this.folder.resolve("data/minecraft/worldgen/biome/hills.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                {"temperature": 0.8, "downfall": 0.4, "effects": {"water_color": "#3f76e4", "foliage_color": 1193046}}""");
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            BiomePaints paints = new BiomePaints(assets, known);
            // Files are read when a biome is met
            paints.at("minecraft:hills", 0, 0);
            paints.at("minecraft:nowhere", 0, 0);
            return paints;
        }
    }

    private static @NotNull Climate climate(float warm, float wet, String modifier) {
        return new Climate(warm, wet, null, null, 0x123456, modifier);
    }

    @Test
    void coloursComeFromTheMaps() throws IOException {
        BiomePaints paints = paints(Map.of("a:dry", climate(2, 0, "none"), "a:cold", climate(-.5f, .9f, "none")));
        Assertions.assertEquals(new BiomeColours(0x32ad00, 0x123456, 0x3f76e4), paints.at("minecraft:hills", 0, 0));
        Assertions.assertEquals(new BiomeColours(0x00ff00, 0x00ffff, 0x123456), paints.at("a:dry", 0, 0));
        // Where it is cold the air holds no water
        Assertions.assertEquals(new BiomeColours(0xffff00, 0xffffff, 0x123456), paints.at("a:cold", 0, 0));
        Assertions.assertEquals(new BiomeColours(0x32ad00, 0x32adff, 0x3f76e4), paints.at("minecraft:nowhere", 0, 0));
    }

    @Test
    void equalColoursAreOneObject() throws IOException {
        BiomePaints paints = paints(Map.of("a:one", climate(.5f, .5f, "none"), "a:other", climate(.5f, .5f, "none")));
        Assertions.assertSame(paints.at("a:one", 0, 0), paints.at("a:other", 9, 9));
    }

    @Test
    void darkForestsAndSwampsHaveGrassOfTheirOwn() throws IOException {
        BiomePaints paints = paints(Map.of("a:dark", climate(.8f, .4f, "dark_forest"), "a:swamp", climate(.8f, .9f, "swamp")));
        Assertions.assertEquals((0x32ac00 + 0x28340a) / 2, paints.at("a:dark", 0, 0).grass());
        int[] seen = new int[2];
        for (int i = 0; i < 1000; i++) {
            int grass = paints.at("a:swamp", i * 7, i * 3).grass();
            Assertions.assertTrue(grass == 0x4c763c || grass == 0x6a7039);
            seen[grass == 0x4c763c ? 0 : 1]++;
        }
        Assertions.assertTrue(seen[0] > 100 && seen[1] > 100);
    }

    @Test
    void otherColoursChangeTheFingerprint() throws IOException {
        long before = paints(Map.of("a:one", climate(.5f, .5f, "none"))).fingerprint();
        Assertions.assertEquals(before, paints(Map.of("a:one", climate(.5f, .5f, "none"))).fingerprint());
        Assertions.assertNotEquals(before, paints(Map.of("a:one", climate(.5f, .6f, "none"))).fingerprint());
    }
}
