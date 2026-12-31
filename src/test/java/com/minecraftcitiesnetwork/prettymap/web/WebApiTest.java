package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.preview.LinkPreviews;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Through a real connection, but for what depends on the time. */
@Timeout(30)
class WebApiTest {

    private static final InetAddress SOMEBODY = InetAddress.ofLiteral("203.0.113.1");

    @TempDir
    private Path folder;
    private final HttpClient client = HttpClient.newHttpClient();
    private final LiveFeed feed = new LiveFeed();
    private final AtomicInteger asked = new AtomicInteger();
    private byte[] markers;
    private boolean isOn = true;
    private WebRules rules = WebRules.USUAL;
    private long now;
    private WebApi api;
    private MapServer server;

    private final class SomeExtras implements MapServer.Extras {

        @Override
        public byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) throws IOException {
            WebApiTest.this.asked.incrementAndGet();
            return layerId == null || layerId.equals("a:shops") ? WebApiTest.this.markers
                    : Pack.zip("{\"from\":0,\"to\":1,\"goneLayers\":[\"x\"],\"layers\":[]}".getBytes(StandardCharsets.UTF_8));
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

    @BeforeEach
    void start() throws IOException {
        this.markers = Pack.zip(("{\"from\":0,\"to\":5,\"goneLayers\":[],\"layers\":[{\"id\":\"a:shops\",\"name\":\"Shops\",\"order\":1,"
                + "\"shown\":true,\"count\":1,\"gone\":[],\"put\":[{\"id\":\"b\",\"point\":[1,2,3],\"label\":\"<b>\"}]},"
                + "{\"id\":\"a:many\",\"name\":\"Many\",\"order\":2,\"shown\":false,\"count\":900,\"gone\":[],\"put\":[]}]}")
                .getBytes(StandardCharsets.UTF_8));
        MapArea area = new MapArea(0, 0, 100, 63);
        GroundMap ground = new GroundMap(new PieceStore(this.folder.resolve("world")), area.west(), area.north(), area.steps());
        short[] heights = new short[Patch.Ground.SPOTS * Patch.Ground.SPOTS];
        Arrays.fill(heights, (short) 128);
        // One house, 64 to 71 blocks east and south of the corner
        heights[8 * Patch.Ground.SPOTS + 8] = 151;
        ground.put(0, 0, new Patch.Ground(0, 0, Patch.Ground.SPOTS, heights, new int[heights.length], new long[heights.length]));
        ground.draw();
        List<WebApi.Shown> worlds = List.of(new WebApi.Shown(world("overworld", area, WorldKind.LAND), "The overworld", ground, this.feed),
                new WebApi.Shown(world("the_end", new MapArea(0, 0, 50, 100, 63), WorldKind.FLOATING), "The the_end",
                        new GroundMap(new PieceStore(this.folder.resolve("end")), area.west(), area.north(), area.steps()), new LiveFeed()));
        this.api = new WebApi(() -> this.isOn, () -> this.rules, () -> worlds, new SomeExtras(), () -> this.now);
        this.server = new MapServer((path, wanted, has) -> null, () -> "Map", () -> "Open", () -> "{}",
                () -> new MapServer.Known("{}", Map.of(), new MapServer.Card("Map", "", false, false, "", null)),
                world -> this.feed, new SomeExtras(), new LinkPreviews(id -> null, () -> false, () -> false),
                () -> "", this.api, () -> this.rules, Logger.getLogger("test"));
        this.server.moveTo(new WebAddress("127.0.0.1", 0, null));
    }

    private @NotNull MapWorld world(@NotNull String id, @NotNull MapArea area, @NotNull WorldKind kind) {
        return new MapWorld(id, this.folder, area, kind);
    }

    @AfterEach
    void stop() {
        this.server.close();
        this.client.close();
    }

    private @NotNull HttpResponse<byte[]> send(@NotNull String path, @NotNull String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/api/v1/" + path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return this.client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private @NotNull String get(int status, @NotNull String path) throws IOException, InterruptedException {
        HttpResponse<byte[]> answer = send(path);
        String text = new String(answer.body(), StandardCharsets.UTF_8);
        Assertions.assertEquals(status, answer.statusCode(), path + " " + text);
        Assertions.assertEquals("*", answer.headers().firstValue("Access-Control-Allow-Origin").orElse(""), path);
        Assertions.assertEquals("application/json", answer.headers().firstValue("Content-Type").orElse(""), path);
        Assertions.assertEquals(status == 200 ? "public, max-age=1" : "no-store",
                answer.headers().firstValue("Cache-Control").orElse(""), path);
        return text;
    }

    @Test
    void whoeverTakesNoAnswersHearsWhy() throws IOException, InterruptedException {
        this.server.onTheWay().allow(0);
        Assertions.assertEquals("{\"error\":\"The server is busy. Ask again in 30 seconds.\"}", get(503, "worlds"));
        Assertions.assertEquals("30", send("worlds").headers().firstValue("Retry-After").orElseThrow());
    }

    @Test
    void switchedOffItIsNotThere() throws IOException, InterruptedException {
        this.isOn = false;
        for (String path : new String[] {"worlds", "height?x=1&z=1", "markers", "players", ""}) {
            HttpResponse<byte[]> answer = send(path);
            Assertions.assertEquals(404, answer.statusCode());
            Assertions.assertEquals(0, answer.body().length);
            Assertions.assertTrue(answer.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
        }
        Assertions.assertEquals(0, this.asked.get());
        // The settings can be read again at any time
        this.isOn = true;
        get(200, "worlds");
    }

    @Test
    void whatIsHiddenIsNotThereEither() throws IOException, InterruptedException {
        this.feed.answer("players", () -> CompletableFuture.completedFuture(new JsonArray()));
        this.rules = new WebRules(true, "", 1, 100, Set.of("heights", "players", "worlds"), Proxies.NONE);
        for (String path : new String[] {"worlds", "height?x=1&z=1", "heights/line?from=0,0&to=1,1&points=2", "heights/area?west=0&north=0&size=8", "players"}) {
            HttpResponse<byte[]> answer = send(path);
            Assertions.assertEquals(404, answer.statusCode(), path);
            Assertions.assertEquals(0, answer.body().length, path);
            Assertions.assertTrue(answer.headers().firstValue("Access-Control-Allow-Origin").isEmpty(), path);
        }
        get(200, "markers");
        Assertions.assertFalse(get(404, "markers?world=nowhere").contains("/worlds"));
        this.rules = WebRules.USUAL;
        get(200, "players");
        get(200, "worlds");
    }

    @Test
    void worldsAreListed() throws IOException, InterruptedException {
        Assertions.assertEquals("{\"worlds\":[{\"id\":\"overworld\",\"name\":\"The overworld\",\"kind\":\"land\",\"middle\":[0,0],"
                + "\"radius\":100,\"sea\":63},{\"id\":\"the_end\",\"name\":\"The the_end\",\"kind\":\"floating\",\"middle\":[0,0],"
                + "\"radius\":100,\"half\":[50,100],\"sea\":63}]}", get(200, "worlds"));
    }

    @Test
    void aHeightIsThatOfItsEightBlocks() throws IOException, InterruptedException {
        Assertions.assertEquals("{\"world\":\"overworld\",\"x\":64,\"z\":71,\"ground\":64,\"roof\":86}", get(200, "height?x=64.9&z=71"));
        Assertions.assertEquals("{\"world\":\"overworld\",\"x\":72,\"z\":71,\"ground\":64,\"roof\":64}",
                get(200, "height?world=overworld&x=72&z=71"));
        Assertions.assertEquals("{\"world\":\"overworld\",\"x\":-1,\"z\":71,\"ground\":null,\"roof\":null}", get(200, "height?x=-0.5&z=71"));
        Assertions.assertEquals("{\"world\":\"the_end\",\"x\":72,\"z\":71,\"ground\":null,\"roof\":null}",
                get(200, "height?world=the_end&x=72&z=71"));
        Assertions.assertTrue(get(200, "height?x=-30000000&z=30000000").contains("null"));
    }

    @Test
    void aLineHasBothItsEnds() throws IOException, InterruptedException {
        Assertions.assertEquals("{\"world\":\"overworld\",\"from\":[-4,68],\"to\":[140,68],\"ground\":[null,64,64],\"roof\":[null,86,64]}",
                get(200, "heights/line?from=-4,68&to=140,68&points=3"));
        JsonObject most = JsonParser.parseString(get(200, "heights/line?from=-30000000,-30000000&to=30000000,30000000&points=512"))
                .getAsJsonObject();
        Assertions.assertEquals(512, most.getAsJsonArray("roof").size());
    }

    @Test
    void anAreaComesRowByRow() throws IOException, InterruptedException {
        Assertions.assertEquals("{\"world\":\"overworld\",\"west\":56,\"north\":64,\"step\":8,\"columns\":3,\"rows\":2,"
                + "\"ground\":[64,64,64,64,64,64],\"roof\":[64,86,64,64,64,64]}",
                get(200, "heights/area?west=63&north=64&size=16"));
        JsonObject largest = JsonParser.parseString(get(200, "heights/area?west=1&north=1&size=512")).getAsJsonObject();
        Assertions.assertEquals(65 * 65, largest.getAsJsonArray("roof").size());
    }

    @Test
    void markersAreThoseOfThePage() throws IOException, InterruptedException {
        String expected = "{\"world\":\"overworld\",\"layers\":[{\"id\":\"a:shops\",\"name\":\"Shops\",\"order\":1,\"shown\":true,"
                + "\"count\":1,\"markers\":[{\"id\":\"b\",\"point\":[1,2,3],\"label\":\"<b>\"}]},"
                + "{\"id\":\"a:many\",\"name\":\"Many\",\"order\":2,\"shown\":false,\"count\":900}]}";
        Assertions.assertEquals(expected, get(200, "markers"));
        get(200, "markers?layer=a%3Ashops");
        get(404, "markers?layer=other");
        get(404, "markers?world=other");
    }

    /** They go from one text to the other piece by piece, and nothing may change on the way. */
    @Test
    void manyMarkersComeAsTheyAre() throws IOException, InterruptedException {
        String many = IntStream.range(0, 3000).mapToObj(i -> "{\"id\":\"m" + i + "\",\"point\":[" + i + ".50,-7,1E+3],\"label\":\"\u00e4 \\\"<" + i
                + ">\",\"more\":{\"a\":[null,true,{}]}}").collect(Collectors.joining(","));
        String head = "{\"id\":\"a:shops\",\"name\":\"Shops\",\"order\":-3,\"shown\":false,\"count\":3000,";
        this.markers = Pack.zip(("{\"from\":0,\"to\":5,\"goneLayers\":[],\"layers\":[" + head + "\"names\":true,\"gone\":[],\"put\":[" + many + "]}]}")
                .getBytes(StandardCharsets.UTF_8));
        Assertions.assertEquals("{\"world\":\"overworld\",\"layers\":[" + head + "\"markers\":[" + many + "]}]}", get(200, "markers"));
    }

    @Test
    void askersWithinASecondShareOneAnswer() throws IOException {
        byte[] first = this.api.answer("markers", "", SOMEBODY, null).join().content();
        this.now += TimeUnit.MILLISECONDS.toNanos(900);
        Assertions.assertSame(first, this.api.answer("markers", "world=overworld", SOMEBODY, null).join().content());
        Assertions.assertEquals(1, this.asked.get());
        this.now += TimeUnit.MILLISECONDS.toNanos(200);
        Assertions.assertSame(first, this.api.answer("markers", "", SOMEBODY, null).join().content(), "still the same markers");
        Assertions.assertEquals(2, this.asked.get());
        this.markers = this.markers.clone();
        this.now += TimeUnit.SECONDS.toNanos(1);
        Assertions.assertNotSame(first, this.api.answer("markers", "", SOMEBODY, null).join().content());
    }

    @Test
    void modulesAnswerWhenTheyCan() throws IOException, InterruptedException {
        get(404, "players");
        CompletableFuture<JsonElement> answer = new CompletableFuture<>();
        this.feed.answer("players", () -> {
            this.asked.incrementAndGet();
            return answer;
        });
        CompletableFuture<HttpResponse<String>> one = later("players");
        CompletableFuture<HttpResponse<String>> other = later("players?world=overworld");
        while (this.asked.get() == 0) {
            Thread.sleep(5);
        }
        this.now += TimeUnit.SECONDS.toNanos(3);
        CompletableFuture<HttpResponse<String>> late = later("players");
        Thread.sleep(200);
        Assertions.assertFalse(one.isDone());
        answer.complete(new JsonArray());
        for (CompletableFuture<HttpResponse<String>> each : List.of(one, other, late)) {
            Assertions.assertEquals("{\"world\":\"overworld\",\"players\":[]}", each.join().body());
        }
        Assertions.assertEquals(1, this.asked.get(), "all waited for the same look");
        Assertions.assertTrue(get(404, "players?world=the_end").contains("nothing"));
        this.feed.forget("players");
        get(404, "players");
    }

    private @NotNull CompletableFuture<HttpResponse<String>> later(@NotNull String path) {
        return this.client.sendAsync(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/api/v1/" + path))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void nobodyWaitsForEverForAModule() throws IOException, InterruptedException {
        this.feed.answer("players", CompletableFuture::new);
        Assertions.assertTrue(get(503, "players").contains("busy"));
    }

    @Test
    void whatIsWrongIsSaid() throws IOException, InterruptedException {
        Map<String, String> wrong = Map.ofEntries(Map.entry("height", "x has to be"), Map.entry("height?x=1", "z has to be"),
                Map.entry("height?x=NaN&z=1", "x has to be"), Map.entry("height?x=1e5&z=1", "x has to be"),
                Map.entry("height?x=30000001&z=1", "x has to be"), Map.entry("height?x=99999999999999999999&z=1", "x has to be"),
                Map.entry("height?x=1&x=2&z=1", "more than once"), Map.entry("height?x=1&z=1&y=1", "Only these"),
                Map.entry("heights/line?from=1,1&to=2,2&points=1", "from 2 to 512"),
                Map.entry("heights/line?from=1,1&to=2,2&points=513", "from 2 to 512"),
                Map.entry("heights/line?from=1,1&to=2,2&points=-5", "from 2 to 512"),
                Map.entry("heights/line?from=1&to=2,2&points=5", "from has to be x and z"),
                Map.entry("heights/line?from=1,1&to=2,2,2&points=5", "to has to be x and z"),
                Map.entry("heights/area?west=0&north=0&size=513", "from 1 to 512"),
                Map.entry("heights/area?west=0&north=0&size=99999999", "from 1 to 512"),
                Map.entry("heights/area?west=0&north=0&size=0", "from 1 to 512"),
                Map.entry("markers?layer=" + "a".repeat(2000), "too long"), Map.entry("worlds?a=%3Cscript%3E", "Nothing can be chosen"));
        for (Map.Entry<String, String> each : wrong.entrySet()) {
            String said = JsonParser.parseString(get(400, each.getKey())).getAsJsonObject().get("error").getAsString();
            Assertions.assertTrue(said.contains(each.getValue()), each.getKey() + ": " + said);
        }
        for (String path : new String[] {"", "height/", "Worlds", "settings", "heights", "height?world=../overworld&x=1&z=1", "worlds/..%5c"}) {
            int status = send(path).statusCode();
            Assertions.assertTrue(status == 404 || status == 400, path + " " + status);
        }
        // Java's own client does not send such an address
        Assertions.assertEquals(400, this.api.answer("height", "x=%zz&z=1", SOMEBODY, null).join().status());
    }

    @Test
    void whoAsksTooOftenHearsWhenToComeBack() throws IOException, InterruptedException {
        for (int i = 0; i < WebRules.USUAL.questions(); i++) {
            Assertions.assertEquals(200, send("worlds", "X-Forwarded-For", "198.51.100.1").statusCode());
        }
        // A visitor can write a header of their own, but the web server's comes last
        HttpResponse<byte[]> answer = send("worlds", "X-Forwarded-For", "198.51.100.9", "X-Forwarded-For", "198.51.100.1");
        Assertions.assertEquals(429, answer.statusCode());
        Assertions.assertEquals("10", answer.headers().firstValue("Retry-After").orElse(""));
        Assertions.assertEquals("*", answer.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
        Assertions.assertEquals(200, send("worlds", "X-Forwarded-For", "198.51.100.2").statusCode());
    }

    @Test
    void largeAnswersComePackedToThoseWhoTakeIt() throws IOException, InterruptedException {
        String path = "heights/area?west=0&north=0&size=256";
        HttpResponse<byte[]> packed = send(path, "Accept-Encoding", "gzip");
        Assertions.assertEquals("gzip", packed.headers().firstValue("Content-Encoding").orElse(""));
        Assertions.assertEquals("Accept-Encoding", packed.headers().firstValue("Vary").orElse(""));
        Assertions.assertArrayEquals(send(path).body(), Pack.unzip(packed.body()));
    }

    @Test
    void onlyReadingIsAllowed() throws IOException, InterruptedException {
        for (String method : new String[] {"POST", "PUT", "DELETE", "OPTIONS"}) {
            HttpResponse<String> answer = this.client.send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + this.server.port() + "/api/v1/worlds"))
                    .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            Assertions.assertEquals(405, answer.statusCode());
            Assertions.assertTrue(answer.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
        }
    }
}
