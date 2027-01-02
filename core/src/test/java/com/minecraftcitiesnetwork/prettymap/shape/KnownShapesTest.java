package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Compares with shapes that were made before by other means. Needs PRETTYMAP_KNOWN. */
@EnabledIfEnvironmentVariable(named = "PRETTYMAP_KNOWN", matches = ".+")
class KnownShapesTest {

    private static final Path KNOWN = Path.of(String.valueOf(System.getenv("PRETTYMAP_KNOWN")));
    private static final int TEXTURE = 15;

    /** The known shapes are written row by row. */
    private static @NotNull JsonObject rows(@NotNull JsonObject columns) {
        JsonArray quads = new JsonArray();
        JsonArray numbers = columns.getAsJsonArray("quads");
        for (int i = 0; i < numbers.get(0).getAsJsonArray().size(); i++) {
            JsonArray quad = new JsonArray();
            for (JsonElement column : numbers) {
                quad.add(column.getAsJsonArray().get(i));
            }
            quads.add(quad);
        }
        JsonArray states = new JsonArray();
        int face = 0;
        int number = 0;
        for (int i = 0; i < columns.getAsJsonArray("faces").size(); i++) {
            JsonArray faces = new JsonArray();
            for (int left = columns.getAsJsonArray("faces").get(i).getAsInt(); left > 0; left--, face++) {
                number += columns.getAsJsonArray("faceQuads").get(face).getAsInt();
                int place = columns.getAsJsonArray("facePlaces").get(face).getAsInt();
                JsonArray one = new JsonArray();
                for (int value : new int[] {number, place & 7, place >> 3 & 1, place >> 4 & 1, place >> 5 & 1}) {
                    one.add(value);
                }
                faces.add(one);
            }
            JsonObject state = new JsonObject();
            state.add("f", faces);
            state.add("o", columns.getAsJsonArray("solid").get(i));
            state.add("s", columns.getAsJsonArray("joins").get(i));
            state.add("w", columns.getAsJsonArray("fluid").get(i));
            states.add(state);
        }
        JsonObject out = new JsonObject();
        out.add("quads", quads);
        out.add("states", states);
        return out;
    }

    @Test
    void everyKindOfBlockLooksTheSame() throws IOException {
        JsonObject report = JsonParser.parseString(Files.readString(
                KNOWN.resolve("reports/generated/reports/blocks.json"))).getAsJsonObject();
        List<String> names = JsonParser.parseString(Files.readString(KNOWN.resolve("states.json"))).getAsJsonArray()
                .asList().stream().map(JsonElement::getAsString).toList();
        JsonObject was = JsonParser.parseString(new String(unzip("web/shapes.json.gz"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        byte[] wasTextures = unzip("web/textures.gz");
        JsonArray looks = JsonParser.parseString(Files.readString(KNOWN.resolve("looks.json"))).getAsJsonArray();
        List<String> different = new ArrayList<>();
        long start = System.nanoTime();
        try (Assets assets = new Assets(List.of(KNOWN.resolve("assets/nexo"), KNOWN.resolve("assets/vanilla")),
                Logger.getLogger("test"))) {
            BlockShapes shapes = new BlockShapes(assets, name -> defaults(report, name), Map.of(), names);
            JsonObject is = rows(JsonParser.parseString(shapes.json()).getAsJsonObject());
            byte[] isTextures = shapes.textures();
            long took = (System.nanoTime() - start) / 1_000_000;
            Map<Integer, Integer> textureDifference = new HashMap<>();
            for (int i = 0; i < names.size(); i++) {
                int number = shapes.numberOf(names.get(i));
                JsonObject a = was.getAsJsonArray("states").get(i).getAsJsonObject();
                JsonObject b = is.getAsJsonArray("states").get(number).getAsJsonObject();
                String result = compare(a, b, was.getAsJsonArray("quads"), is.getAsJsonArray("quads"), wasTextures,
                        isTextures, textureDifference);
                JsonArray look = looks.get(i).getAsJsonArray();
                int colour = shapes.colour(number);
                int apart = Math.max(Math.abs((colour >> 16 & 255) - look.get(0).getAsInt()),
                        Math.max(Math.abs((colour >> 8 & 255) - look.get(1).getAsInt()),
                                Math.abs((colour & 255) - look.get(2).getAsInt())));
                if (apart > 2 || Math.abs(shapes.fill(number) - look.get(3).getAsFloat()) > 1e-6
                        && !names.get(i).contains("side_chain") && !names.get(i).equals("minecraft:pink_petals")) {
                    result += " colour " + look + " -> " + Integer.toHexString(colour) + " " + shapes.fill(number);
                }
                if (!result.isEmpty()) {
                    different.add(names.get(i) + result);
                }
            }
            String summary = names.size() - different.size() + " the same, " + different.size() + " different, " + took
                    + " ms, largest texture difference "
                    + textureDifference.values().stream().mapToInt(Integer::intValue).max().orElse(0) + "\n"
                    + String.join("\n", different.stream().limit(25).toList());
            Files.writeString(Path.of("build/known-shapes.txt"), summary);
            Assertions.assertTrue(different.isEmpty(), summary);
        }
    }

    private static @NotNull String compare(@NotNull JsonObject a, @NotNull JsonObject b, @NotNull JsonArray wasQuads,
                                           @NotNull JsonArray isQuads, byte @NotNull [] wasTextures,
                                           byte @NotNull [] isTextures, @NotNull Map<Integer, Integer> apart) {
        StringBuilder out = new StringBuilder();
        for (String key : List.of("o", "s", "w")) {
            if (!a.get(key).equals(b.get(key))) {
                out.append(' ').append(key).append(' ').append(a.get(key)).append(" -> ").append(b.get(key));
            }
        }
        JsonArray wasFaces = a.getAsJsonArray("f");
        JsonArray isFaces = b.getAsJsonArray("f");
        if (wasFaces.size() != isFaces.size()) {
            return out + " faces " + wasFaces.size() + " -> " + isFaces.size();
        }
        for (int i = 0; i < wasFaces.size(); i++) {
            JsonArray wasFace = wasFaces.get(i).getAsJsonArray();
            JsonArray isFace = isFaces.get(i).getAsJsonArray();
            JsonArray wasQuad = wasQuads.get(wasFace.get(0).getAsInt()).getAsJsonArray();
            JsonArray isQuad = isQuads.get(isFace.get(0).getAsInt()).getAsJsonArray();
            for (int k = 1; k < 5; k++) {
                if (wasFace.get(k).getAsInt() != isFace.get(k).getAsInt()) {
                    return out + " face " + i + " " + wasFace + " -> " + isFace;
                }
            }
            for (int k = 0; k < wasQuad.size(); k++) {
                if (k != TEXTURE && Math.abs(wasQuad.get(k).getAsDouble() - isQuad.get(k).getAsDouble()) > .0011) {
                    return out + " shape " + i + " " + wasQuad + " -> " + isQuad;
                }
            }
            int number = isQuad.get(TEXTURE).getAsInt();
            int from = wasQuad.get(TEXTURE).getAsInt() * Texture.BYTES;
            int most = apart.computeIfAbsent(number, key -> {
                int largest = 0;
                for (int k = 0; k < Texture.BYTES; k++) {
                    int to = key * Texture.BYTES;
                    // A difference counts as much as the dot can be seen
                    int seen = k % 4 == 3 ? 255 : isTextures[to + (k | 3)] & 255;
                    largest = Math.max(largest, Math.abs((wasTextures[from + k] & 255) - (isTextures[to + k] & 255))
                            * seen / 255);
                }
                return largest;
            });
            // Large pictures are shrunk by another program here, which rounds edges a little differently
            if (most > 25) {
                return out + " texture " + number + " apart by " + most;
            }
        }
        return out.toString();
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

    private static byte @NotNull [] unzip(@NotNull String file) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(KNOWN.resolve(file)))) {
            return in.readAllBytes();
        }
    }
}
