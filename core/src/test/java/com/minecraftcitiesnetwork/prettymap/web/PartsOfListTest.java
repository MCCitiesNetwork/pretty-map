package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.build.OneChair;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.TestSettings;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Pages of a large world get the list of its files in parts. They go the whole way here, through the web server, as a page would ask. */
@Timeout(60)
class PartsOfListTest {

    private static final int REACH = 4;
    /** The levels that only come with the parts. */
    private static final Set<String> NEAR = Set.of("0", "1", "2", "7");

    private static final class Nothing implements MapServer.Extras {

        @Override
        public byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) {
            return new byte[0];
        }

        @Override
        public byte @Nullable [] icon(@NotNull String name) {
            return null;
        }

        @Override
        public byte @Nullable [] appIcon() {
            return null;
        }
    }

    @TempDir
    private Path folder;

    private static @NotNull HttpResponse<byte[]> get(@NotNull PrettyMap map, @NotNull String path) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + map.port() + path)).build(), HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    /** Each file as level, x, z, pieces and version. */
    private static @NotNull Set<String> files(@NotNull PrettyMap map, @NotNull String path) throws IOException, InterruptedException {
        HttpResponse<byte[]> answer = get(map, path);
        Assertions.assertEquals(200, answer.statusCode(), path);
        Set<String> found = new TreeSet<>();
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(answer.body()))) {
            JsonObject files = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("files");
            for (Map.Entry<String, JsonElement> level : files.entrySet()) {
                List<int[]> columns = StreamSupport.stream(level.getValue().getAsJsonArray().spliterator(), false).map(JsonElement::getAsJsonArray)
                        .map(PartsOfListTest::numbers).toList();
                int x = 0;
                int z = 0;
                int version = 0;
                for (int i = 0; i < columns.getFirst().length; i++) {
                    x += columns.get(0)[i];
                    z += columns.get(1)[i];
                    version += columns.get(3)[i];
                    found.add(level.getKey() + " " + x + " " + z + " " + columns.get(2)[i] + " " + version);
                }
            }
        }
        return found;
    }

    /** Those of the whole list that only come with the parts in a large world. */
    private static @NotNull Set<String> nearFiles(@NotNull PrettyMap map, @NotNull String data) throws IOException, InterruptedException {
        Set<String> files = files(map, data + "list.gz");
        files.removeIf(file -> !NEAR.contains(file.split(" ")[0]));
        return files;
    }

    private static int @NotNull [] numbers(@NotNull JsonArray numbers) {
        return StreamSupport.stream(numbers.spliterator(), false).mapToInt(JsonElement::getAsInt).toArray();
    }

    /** A world that is not the first one has a folder in its addresses. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void partsHaveTheSameFilesAsTheWholeList(int place) throws IOException, InterruptedException {
        RandomWorld blocks = new RandomWorld(new Random(3), new ChunkPlace(-REACH, -REACH), new ChunkPlace(REACH - 1, REACH - 1));
        TestWorld.write(this.folder.resolve("region"), 1, blocks.all(), chunk -> blocks.at(chunk.x(), chunk.z()));
        SmallMap.writePack(this.folder.resolve("pack"));
        int port;
        try (ServerSocket any = new ServerSocket(0)) {
            port = any.getLocalPort();
        }
        WorldSettings wanted = new WorldSettings("town", "Town", 0, 0, REACH * 16, 0, null, null);
        PrettyMapSettings settings = TestSettings.with(List.of(wanted), Map.of("title", "Map", "address", "127.0.0.1", "port", port, "core-percent", 100));
        try (PrettyMap map = new PrettyMap(new AtomicReference<>(settings), this.folder.resolve("map"), this.folder,
                new PrettyMap.Surroundings(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), null, () -> false), new Nothing(), Logger.getLogger("test"))) {
            map.start(List.of());
            map.add(new MapWorld("town", this.folder.resolve("region"), new MapArea(0, 0, REACH * 16, 63), WorldKind.LAND), new PrettyMap.Wish(place, wanted), LiveChunks.NONE);
            // What stands there has files of its own
            map.worker().showProps("town", new OneChair(new ChunkPlace(-2, 1)));
            String data = "/data/" + (place == 0 ? "" : "worlds/town/");
            while (!map.isOpen("town")) {
                TimeUnit.MILLISECONDS.sleep(20);
            }
            Set<String> parts;
            Set<String> whole;
            do {
                whole = nearFiles(map, data);
                parts = new TreeSet<>();
                for (String part : new String[] {"0_0", "-1_0", "0_-1", "-1_-1"}) {
                    parts.addAll(files(map, data + "list/" + part + ".gz"));
                }
                // Until all is drawn, and no file came between the questions
            } while (!NEAR.equals(whole.stream().map(file -> file.split(" ")[0]).collect(Collectors.toSet()))
                    || whole.stream().filter(file -> file.startsWith("0 ")).count() < 4 || !whole.equals(nearFiles(map, data)));
            Assertions.assertEquals(whole, parts);
            for (String file : parts) {
                String[] numbers = file.split(" ");
                String path = data + numbers[0] + "/" + numbers[1] + "_" + numbers[2] + ".gz?v=" + numbers[4];
                Assertions.assertEquals(200, get(map, path).statusCode(), path);
            }
            Assertions.assertEquals(Set.of(), files(map, data + "list/-3662_3662.gz"), "nothing is there, 30 million blocks away, and the page may know that");
            Assertions.assertEquals(404, get(map, data + "list/0.gz").statusCode());
        }
    }
}
