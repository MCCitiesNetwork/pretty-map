package com.minecraftcitiesnetwork.prettymap.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Compares with a city that was built before by other means. Needs PRETTYMAP_KNOWN and PRETTYMAP_WORLD. */
@EnabledIfEnvironmentVariable(named = "PRETTYMAP_KNOWN", matches = ".+")
class KnownCityTest {

    private static final Path KNOWN = Path.of(String.valueOf(System.getenv("PRETTYMAP_KNOWN")));
    private static final Path WORLD = Path.of(String.valueOf(System.getenv("PRETTYMAP_WORLD")));

    @Test
    void everyPieceIsTheSame() throws IOException {
        Looks looks = new KnownLooks();
        AtomicInteger same = new AtomicInteger();
        List<String> different = new ArrayList<>();
        int[] patches = {11, 16, 12, 16, 10, 15, 13, 14, 7, 7, 8, 7, 5, 12, 16, 9, 4, 18, 18, 18, 12, 4, 14, 20};
        long start = System.nanoTime();
        IntStream.range(0, 4).parallel().forEach(thread -> {
            PatchBuilder builder = new PatchBuilder(looks);
            for (int i = thread * 2; i < patches.length; i += 8) {
                Patch patch = builder.build(new PatchView(patches[i], patches[i + 1], WorldKind.LAND),
                        KnownCityTest::chunk);
                for (Piece piece : patch.pieces()) {
                    if (piece.content() == null) {
                        continue;
                    }
                    String file = (piece.level() == 0 ? "t" : "v/" + piece.level()) + "/" + piece.x() + "_" + piece.z();
                    String result = compare(file, PieceReader.bytes(piece.content()));
                    if (result == null) {
                        same.incrementAndGet();
                    } else {
                        synchronized (different) {
                            different.add(file + " " + result);
                        }
                    }
                }
            }
        });
        String summary = same + " the same, " + different.size() + " different, "
                + (System.nanoTime() - start) / 1_000_000 + " ms: " + different.stream().limit(20).toList();
        Files.writeString(Path.of("build/known-city.txt"), summary);
        Assertions.assertTrue(different.isEmpty(), summary);
    }

    private static @NotNull List<ChunkSection> chunk(int x, int z) {
        try {
            List<ChunkSection> sections = new RegionFolder(WORLD).chunk(x, z);
            return sections == null ? List.of() : sections;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static String compare(@NotNull String file, byte @NotNull [] is) {
        Path path = KNOWN.resolve("web/" + file + ".gz");
        if (Files.notExists(path)) {
            return "is new";
        }
        try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(path))) {
            // The known city has every cell written out: all low bytes, then all high bytes
            byte[] was = in.readAllBytes();
            PieceReader piece = new PieceReader(is);
            char[] cells = piece.cells();
            if (was.length != 4 + 2 * cells.length || (was[0] & 255) != piece.lowest()) {
                return "size " + was.length + " -> " + (4 + 2 * cells.length);
            }
            int count = 0;
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] != ((was[4 + i] & 255) | (was[4 + cells.length + i] & 255) << 8)) {
                    count++;
                }
            }
            return count == 0 ? null : count + " of " + cells.length + " cells";
        } catch (IOException ex) {
            return ex.toString();
        }
    }

    private static final class KnownLooks implements Looks {

        private final Map<String, Integer> numbers = new HashMap<>();
        private final List<String> names = new ArrayList<>();
        private final JsonArray solid = json("opaque.json");
        private final JsonArray looks = json("looks.json");
        private final boolean[] solids = new boolean[65536];
        private final int[] colours = new int[65536];
        private final float[] fills = new float[65536];

        KnownLooks() throws IOException {
            for (JsonElement name : json("states.json")) {
                int i = this.names.size();
                this.numbers.put(name.getAsString(), i);
                this.names.add(name.getAsString());
                JsonArray look = this.looks.get(i).getAsJsonArray();
                this.solids[i] = this.solid.get(i).getAsInt() == 1;
                this.colours[i] = look.get(0).getAsInt() << 16 | look.get(1).getAsInt() << 8 | look.get(2).getAsInt();
                this.fills[i] = look.get(3).getAsFloat();
            }
        }

        private static JsonArray json(String file) throws IOException {
            return JsonParser.parseString(Files.readString(KNOWN.resolve(file))).getAsJsonArray();
        }

        @Override
        public int numberOf(@NotNull String state) {
            return this.numbers.getOrDefault(state, 0);
        }

        @Override
        public boolean isSolid(int state) {
            return this.solids[state];
        }

        @Override
        public boolean isGlass(int state) {
            return state < this.names.size() && this.names.get(state).contains("glass");
        }

        @Override
        public boolean isWater(int state) {
            return state < this.names.size() && this.names.get(state).startsWith("minecraft:water");
        }

        @Override
        public int colour(int state) {
            return this.colours[state];
        }

        @Override
        public float fill(int state) {
            return this.fills[state];
        }
    }
}
