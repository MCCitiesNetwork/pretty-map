package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Whether a real city is still drawn as it was before a change to the code. {@code PRETTYMAP_SAME} names a file: the
 * first run writes the sums of all pieces into it, later runs compare with them. Needs PRETTYMAP_KNOWN and PRETTYMAP_WORLD.
 */
@EnabledIfEnvironmentVariable(named = "PRETTYMAP_SAME", matches = ".+")
class SameDrawingTest {

    private static final Path SUMS = Path.of(String.valueOf(System.getenv("PRETTYMAP_SAME")));

    @Test
    void everyPieceIsAsBefore() throws IOException {
        Path known = Path.of(System.getenv("PRETTYMAP_KNOWN"));
        RegionFolder regions = new RegionFolder(Path.of(System.getenv("PRETTYMAP_WORLD")));
        Map<String, Long> sums = new TreeMap<>();
        try (Assets assets = new Assets(List.of(known.resolve("assets/nexo"), known.resolve("assets/vanilla")),
                Logger.getLogger("test"))) {
            PatchBuilder builder = new PatchBuilder(new BlockShapes(assets, name -> Map.of(), Map.of(), List.of()));
            for (WorldKind kind : WorldKind.values()) {
                int step = kind == WorldKind.LAND ? 2 : 6;
                for (int i = 0; i < 24 * 24; i += step + 1) {
                    Patch patch = builder.build(new PatchView(i % 24, i / 24, kind), (x, z) -> chunk(regions, x, z));
                    for (Piece piece : patch.pieces()) {
                        if (piece.content() == null) {
                            continue;
                        }
                        sums.put(kind + " " + piece.level() + "/" + piece.x() + "_" + piece.z(), sum(PieceReader.bytes(piece.content())));
                    }
                    ByteBuffer ground = ByteBuffer.allocate(patch.ground().getFirst().heights().length * 6);
                    for (int k = 0; k < patch.ground().getFirst().heights().length; k++) {
                        ground.putShort(patch.ground().getFirst().heights()[k]).putInt(patch.ground().getFirst().colours()[k]);
                    }
                    sums.put(kind + " ground " + i, sum(ground.array()));
                }
            }
        }
        List<String> lines = sums.entrySet().stream().map(sum -> sum.getKey() + " " + sum.getValue()).toList();
        if (Files.notExists(SUMS)) {
            Files.write(SUMS, lines);
        }
        Assertions.assertEquals(Files.readAllLines(SUMS), lines);
    }

    private static long sum(byte @NotNull [] content) {
        CRC32 sum = new CRC32();
        sum.update(content);
        return sum.getValue();
    }

    private static @NotNull List<ChunkSection> chunk(@NotNull RegionFolder regions, int x, int z) {
        try {
            List<ChunkSection> sections = regions.chunk(x, z);
            return sections == null ? List.of() : sections;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
