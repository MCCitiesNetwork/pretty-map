package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What stands in water has to say so, or the water beside it ends there with a wall. */
class InWaterTest {

    private static final int FACES_OF_WATER = 10;
    private static final int BELOW_MORE = 128;

    @TempDir
    Path folder;

    @Test
    void kelpAndSoakedBlocksBringTheirWater() throws IOException {
        Path pack = this.folder.resolve("assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        for (String block : new String[] {"kelp", "fence", "stone"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"cube\"}}}");
        }
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":[{\"from\":"
                + "[4,0,4],\"to\":[12,16,12],\"faces\":{\"up\":{\"texture\":\"#a\"}}}]}");
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            BlockShapes shapes = new BlockShapes(assets, name -> Map.of(), Map.of(), List.of());
            int kelp = shapes.numberOf("minecraft:kelp");
            int soaked = shapes.numberOf("minecraft:fence[waterlogged=true]");
            int dry = shapes.numberOf("minecraft:fence[waterlogged=false]");
            String text = shapes.json();
            shapes.relax();
            Assertions.assertEquals(text, shapes.json());
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            JsonArray fluid = json.getAsJsonArray("fluid");
            JsonArray faces = json.getAsJsonArray("faces");
            Assertions.assertEquals(1, fluid.get(kelp).getAsInt());
            Assertions.assertEquals(1, fluid.get(soaked).getAsInt());
            Assertions.assertEquals(0, fluid.get(dry).getAsInt());
            Assertions.assertEquals(faces.get(dry).getAsInt() + FACES_OF_WATER, faces.get(soaked).getAsInt());
            JsonArray places = json.getAsJsonArray("facePlaces");
            int last = IntStream.rangeClosed(0, soaked).map(kind -> faces.get(kind).getAsInt()).sum();
            Assertions.assertEquals(4, IntStream.range(last - FACES_OF_WATER, last)
                    .filter(face -> (places.get(face).getAsInt() & BELOW_MORE) != 0).count(), "sides without a slit below more water");
            Assertions.assertEquals(shapes.colour(dry), shapes.colour(soaked), "from afar it looks as before");
            Assertions.assertEquals(shapes.fill(dry), shapes.fill(soaked));
            BlockShapes fewer = new BlockShapes(assets, name -> Map.of(), Map.of(), Set.of("minecraft:fence", "minecraft:water"), shapes.names());
            JsonObject now = JsonParser.parseString(fewer.json()).getAsJsonObject();
            Assertions.assertEquals(shapes.names(), fewer.names(), "the numbers stay");
            Assertions.assertEquals(0, now.getAsJsonArray("faces").get(dry).getAsInt());
            Assertions.assertEquals(FACES_OF_WATER, now.getAsJsonArray("faces").get(soaked).getAsInt(), "no hole in the water");
            Assertions.assertEquals(FACES_OF_WATER, now.getAsJsonArray("faces").get(shapes.numberOf("minecraft:water")).getAsInt());
        }
    }
}
