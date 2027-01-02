package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

@Execution(ExecutionMode.CONCURRENT)
class BiomeMapTest {

    private static final BiomeColours USUAL = new BiomeColours(0x102030, 0x405060, 0x708090);
    private static final BiomeColours OTHER = new BiomeColours(0x907050, 0x405060, 0x000000);
    private static final RandomWorld.KnownLooks LOOKS = new RandomWorld.KnownLooks();
    private static final List<BiomeColours> KNOWN = RandomWorld.BIOMES.stream().map(name -> LOOKS.biome(name, 0, 0)).toList();

    /** Ground that a biome paints: leaves or water. */
    private static @NotNull Patch patch(@NotNull String kind, @NotNull PlaceBiome biomes) {
        return new PatchBuilder(LOOKS).build(new PatchView(0, 0, WorldKind.LAND), (chunkX, chunkZ) -> {
            String[] names = new String[64];
            Arrays.setAll(names, i -> biomes.at(chunkX * 4 + i % 4, chunkZ * 4 + i / 4 % 4));
            return List.of(new ChunkSection(-4, new String[] {"minecraft:stone"}, null, Biomes.of(names)),
                    new ChunkSection(-3, new String[] {kind}, null, Biomes.of(names)));
        });
    }

    /** Which biome 4 x 4 blocks have. */
    private interface PlaceBiome {
        @NotNull String at(int x, int z);
    }

    private static @NotNull PieceReader first(@NotNull Patch patch, int level) {
        return new PieceReader(PieceReader.bytes(patch.pieces().stream().filter(piece -> piece.level() == level).findFirst()
                .orElseThrow().content()));
    }

    @RepeatedTest(20)
    void piecesSayWhichColoursTheyHave(@NotNull RepetitionInfo info) {
        Random random = new Random(info.getCurrentRepetition());
        String[] names = new String[72 * 72];
        int same = random.nextInt(1, 200);
        for (int i = 0; i < names.length; i++) {
            names[i] = i > 0 && random.nextInt(same) > 0 ? names[i - 1] : RandomWorld.BIOMES.get(random.nextInt(4));
        }
        PlaceBiome biomes = (x, z) -> names[Math.clamp(z + 4, 0, 71) * 72 + Math.clamp(x + 4, 0, 71)];
        for (Piece piece : patch("minecraft:oak_leaves", biomes).pieces()) {
            if (piece.level() == 0) {
                List<BiomeColours> read = new PieceReader(PieceReader.bytes(piece.content())).biomes();
                for (int i = 0; i < read.size(); i++) {
                    String name = biomes.at(piece.x() * 16 - 1 + i % 18, piece.z() * 16 - 1 + i / 18);
                    Assertions.assertEquals(LOOKS.biome(name, 0, 0), read.get(i));
                }
            }
        }
    }

    @Test
    void theUsualBiomeTakesNoRoom() {
        Assertions.assertEquals(0, new BiomeMap(USUAL).ofPiece(1, 2).length);
        BiomeMap other = new BiomeMap(USUAL);
        for (int i = 0; i < 80 * 80; i++) {
            other.put(i % 80, i / 80, OTHER);
        }
        Assertions.assertEquals(1 + 9, other.ofPiece(1, 2).length);
        BiomeMap half = new BiomeMap(USUAL);
        for (int i = 0; i < 80 * 40; i++) {
            half.put(i % 80, i / 80, OTHER);
        }
        // The border runs through the third row of pieces
        Assertions.assertTrue(half.ofPiece(1, 2).length < 30 || half.ofPiece(1, 1).length < 30);
    }

    @Test
    void biomesRunIntoEachOther() {
        BiomeMap map = new BiomeMap(USUAL);
        for (int z = 0; z < 80; z++) {
            map.put(20, z, OTHER);
        }
        Assertions.assertEquals(new Box(76, 0, 12, 320), map.takeChanged());
        Assertions.assertNull(map.takeChanged());
        Assertions.assertSame(USUAL, map.ofPlace(18, 7));
        Assertions.assertNull(map.ofPlace(19, 7));
        Assertions.assertEquals(USUAL, map.ofColumn(77, 40));
        int last = 0x10;
        for (int x = 78; x < 82; x++) {
            int red = map.ofColumn(x, 40).grass() >> 16;
            Assertions.assertTrue(red > last, "more and more of the other");
            last = red;
        }
        Assertions.assertEquals(map.ofColumn(81, 40), map.ofColumn(82, 40), "the same on both sides of its middle");
    }

    /** All levels take the colour of the biome. */
    @Test
    void whatIsSeenFromAfarHasTheColourOfItsBiome() {
        for (int i = 0; i < KNOWN.size(); i++) {
            String name = RandomWorld.BIOMES.get(i);
            // Every other chunk, as leaves without open sides have a colour only on top
            Patch patch = new PatchBuilder(LOOKS).build(new PatchView(0, 0, WorldKind.LAND), (chunkX, chunkZ) -> List.of(
                    new ChunkSection(-4, new String[] {"minecraft:stone"}, null, Biomes.of(all(name))),
                    new ChunkSection(-3, new String[] {(chunkX + chunkZ & 1) == 0 ? "minecraft:oak_leaves" : "minecraft:air"}, null,
                            Biomes.of(all(name)))));
            int expected = 0;
            int ofGround = 0;
            for (int shift = 0; shift < 24; shift += 8) {
                expected |= 0x90 * (KNOWN.get(i).leaves() >> shift & 255) / 255 << shift;
                // With the darker sides of four blocks, as before
                ofGround |= Math.round((expected >> shift & 255) * .854f) << shift;
            }
            near(ofGround, patch.ground().getFirst().colours()[5]);
            near(expected, fromFifteen(first(patch, 1).cell(7, 15, 5) - 1));
            near(expected, fromFifteen(first(patch, 2).cell(3, 7, 2) - 1));
            near(expected, fromFifteen(first(patch, 1).skin(8, 8) & 0x7fff));
        }
    }

    /** The sea bed often has another one. */
    @Test
    void waterHasTheBiomeOfItsSurface() {
        Patch patch = new PatchBuilder(LOOKS).build(new PatchView(0, 0, WorldKind.LAND), (chunkX, chunkZ) -> List.of(
                new ChunkSection(-4, new String[] {"minecraft:stone"}, null, Biomes.of(all("test:cold"))),
                new ChunkSection(-3, new String[] {"minecraft:water"}, null, Biomes.of(all("test:cold"))),
                new ChunkSection(-2, new String[] {"minecraft:water"}, null, Biomes.of(all("test:marsh")))));
        List<BiomeColours> read = first(patch, 0).biomes();
        Assertions.assertEquals(LOOKS.biome("test:marsh", 0, 0), read.getFirst());
    }

    /** A bridge can be so high that it lies in another biome than the water below it. */
    @Test
    void waterBelowABridgeKeepsItsOwnBiome() {
        Patch patch = new PatchBuilder(LOOKS).build(new PatchView(0, 0, WorldKind.LAND), (chunkX, chunkZ) -> {
            List<ChunkSection> sections = new ArrayList<>(List.of(
                    new ChunkSection(-4, new String[] {"minecraft:stone"}, null, Biomes.of(all("test:cold"))),
                    new ChunkSection(-3, new String[] {"minecraft:water"}, null, Biomes.of(all("test:marsh")))));
            if (chunkX == 0) {
                long[] deck = new long[256];
                Arrays.fill(deck, 0, 16, 0x1111111111111111L);
                sections.add(new ChunkSection(-1, new String[] {"minecraft:air", "minecraft:stone"}, deck,
                        Biomes.of(all("test:cold"))));
            }
            return sections;
        });
        BiomeColours above = LOOKS.biome("test:cold", 0, 0);
        BiomeColours below = LOOKS.biome("test:marsh", 0, 0);
        // The bridge covers the first 16 of the 64 blocks
        BiomeColours read = first(patch, 0).biomes().get(8 * BiomeMap.PIECE + 2);
        Assertions.assertEquals(new BiomeColours(above.grass(), above.leaves(), below.water()), read);
    }

    private static @NotNull String @NotNull [] all(@NotNull String name) {
        String[] names = new String[64];
        Arrays.fill(names, name);
        return names;
    }

    @Test
    void cellsSayThatTheyAreWater() {
        for (int level = 1; level <= 2; level++) {
            int top = (32 >> level) - 1;
            Assertions.assertNotEquals(0, first(patch("minecraft:water", (x, z) -> "test:marsh"), level).cell(8, top, 8) & 0x8000);
            Assertions.assertEquals(0, first(patch("minecraft:oak_leaves", (x, z) -> "test:cold"), level).cell(8, top, 8) & 0x8000);
        }
    }

    private static int fromFifteen(int colour) {
        return (colour >> 10 & 31) * 255 / 31 << 16 | (colour >> 5 & 31) * 255 / 31 << 8 | (colour & 31) * 255 / 31;
    }

    private static void near(int expected, int colour) {
        for (int shift = 0; shift < 24; shift += 8) {
            Assertions.assertEquals(expected >> shift & 255, colour >> shift & 255, 10,
                    () -> Integer.toHexString(expected) + " and " + Integer.toHexString(colour));
        }
    }
}
