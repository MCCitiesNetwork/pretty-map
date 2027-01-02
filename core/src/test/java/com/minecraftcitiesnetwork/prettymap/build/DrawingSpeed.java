package com.minecraftcitiesnetwork.prettymap.build;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PatchView;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** How long each step of drawing takes on a real city. Needs PRETTYMAP_KNOWN and PRETTYMAP_WORLD. */
@EnabledIfEnvironmentVariable(named = "PRETTYMAP_SPEED", matches = ".+")
class DrawingSpeed {

    private static final Path KNOWN = Path.of(String.valueOf(System.getenv("PRETTYMAP_KNOWN")));
    private static final int[] PATCHES = {11, 16, 12, 16, 10, 15, 13, 14, 7, 7, 8, 7, 5, 12, 16, 9, 4, 18, 18, 18, 12, 4,
            14, 20};

    /** The first ones are slower, until Java has translated the busiest parts. */
    private static final int ROUNDS = 6;

    @TempDir
    private Path folder;

    @Test
    void measure() throws IOException {
        JsonObject report = JsonParser.parseString(Files.readString(
                KNOWN.resolve("reports/generated/reports/blocks.json"))).getAsJsonObject();
        RegionFolder regions = new RegionFolder(Path.of(System.getenv("PRETTYMAP_WORLD")));
        try (Assets assets = new Assets(List.of(KNOWN.resolve("assets/nexo"), KNOWN.resolve("assets/vanilla")),
                Logger.getLogger("test"))) {
            BlockShapes shapes = new BlockShapes(assets, name -> defaults(report, name), Map.of(), List.of());
            PatchBuilder builder = new PatchBuilder(shapes);
            // Blocks are numbered as they are met, and pieces must not depend on the order in which chunks are looked at
            for (int i = 0; i < PATCHES.length; i += 2) {
                for (int chunk = 0; chunk < 400; chunk++) {
                    List<ChunkSection> sections = regions.chunk(PATCHES[i] * 16 - 2 + chunk % 20,
                            PATCHES[i + 1] * 16 - 2 + chunk / 20);
                    if (sections != null) {
                        sections.forEach(section -> List.of(section.kinds()).forEach(shapes::numberOf));
                    }
                }
            }
            StringBuilder out = new StringBuilder();
            CRC32 content = new CRC32();
            for (int round = 0; round < ROUNDS; round++) {
                PieceStore store = new PieceStore(this.folder.resolve("round" + round));
                long[] spent = new long[5];
                for (int i = 0; i < PATCHES.length; i += 2) {
                    long start = System.nanoTime();
                    Map<Long, List<ChunkSection>> chunks = new HashMap<>();
                    for (int z = PATCHES[i + 1] * 16 - 2; z < PATCHES[i + 1] * 16 + 18; z++) {
                        for (int x = PATCHES[i] * 16 - 2; x < PATCHES[i] * 16 + 18; x++) {
                            List<ChunkSection> chunk = regions.chunk(x, z);
                            chunks.put((long) x << 32 | z, chunk == null ? List.of() : chunk);
                        }
                    }
                    long read = System.nanoTime();
                    PatchView view = new PatchView(PATCHES[i], PATCHES[i + 1], WorldKind.LAND);
                    Patch patch = builder.build(view, (x, z) -> chunks.get((long) x << 32 | z));
                    long built = System.nanoTime();
                    store.put(patch.pieces());
                    patch.pieces().stream().map(Piece::content).filter(Objects::nonNull)
                            .forEach(bytes -> content.update(bytes.duplicate()));
                    patch.ground().forEach(ground -> content.update(Arrays.toString(ground.colours()).getBytes()));
                    spent[0] += read - start;
                    spent[1] += built - read;
                    long stored = System.nanoTime();
                    spent[2] += stored - built;
                    // One block, high up in the middle of the patch
                    chunks.compute((long) (PATCHES[i] * 16 + 7) << 32 | PATCHES[i + 1] * 16 + 7, (place, old) -> {
                        long[] data = new long[256];
                        data[0] = 1;
                        return Stream.concat(old.stream().filter(section -> section.y() != 7), Stream.of(new ChunkSection(7,
                                new String[] {"minecraft:air", "minecraft:gold_block"}, data))).toList();
                    });
                    Patch change = builder.update(view, List.of(new ChunkPlace(PATCHES[i] * 16 + 7,
                            PATCHES[i + 1] * 16 + 7)), (x, z) -> chunks.get((long) x << 32 | z));
                    long updated = System.nanoTime();
                    store.put(change.pieces());
                    spent[3] += updated - stored;
                    spent[4] += System.nanoTime() - updated;
                }
                out.append(String.format("round %d, ms per patch: read %.1f, build %.1f, pack and write %.1f; for one block: build %.1f,"
                                + " pack and write %.1f%n", round, spent[0] / 12e6, spent[1] / 12e6,
                        spent[2] / 12e6, spent[3] / 12e6, spent[4] / 12e6));
            }
            // The same as before, unless something is drawn in another way
            out.append(String.format("content %08x%n", content.getValue()));
            Files.writeString(Path.of("build/speed.txt"), out);
        }
    }

    private static @NotNull Map<String, String> defaults(@NotNull JsonObject report, @NotNull String name) {
        Map<String, String> out = new HashMap<>();
        if (report.has(name)) {
            for (JsonElement state : report.getAsJsonObject(name).getAsJsonArray("states")) {
                JsonObject one = state.getAsJsonObject();
                if (one.has("default") && one.has("properties")) {
                    one.getAsJsonObject("properties").asMap().forEach((k, v) -> out.put(k, v.getAsString()));
                }
            }
        }
        return out;
    }
}
