package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.preview.LinkPreviews;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(20)
class MapServerTest {

    /** How the headers of a good answer begin over HTTP/2. */
    private static final byte OK = (byte) 0x88;

    @TempDir
    private Path folder;
    private final LiveFeed feed = new LiveFeed();
    private final HttpClient client = HttpClient.newHttpClient();
    private MapServer server;
    private MapServer.Card card = new MapServer.Card("Map", "", false, false, "", null);
    private String title = "Map";
    private boolean isApiOn;
    private volatile boolean isBroken;
    private final CountDownLatch answers = new CountDownLatch(1);
    private volatile boolean isSlow;
    private Runnable onRead = () -> { };
    private byte[] list = {1, 2, 3};
    private String link = "";
    private WebRules rules = WebRules.USUAL;
    private byte @Nullable [] appIcon;

    @BeforeEach
    void start() throws IOException {
        Files.createDirectories(this.folder.resolve("map/0"));
        Files.writeString(this.folder.resolve("map/0/-1_2.gz"), "piece");
        Files.writeString(this.folder.resolve("map/chunks.gz"), "private");
        Files.createDirectories(this.folder.resolve("map/worlds/the_end/0"));
        Files.writeString(this.folder.resolve("map/worlds/the_end/0/1_1.gz"), "end");
        Files.writeString(this.folder.resolve("map/worlds/the_end/chunks.gz"), "private");
        Files.writeString(this.folder.resolve("secret.gz"), "private");
        this.server = new MapServer(this::read, () -> this.title, () -> "Open the map", () -> "{}", () -> new MapServer.Known("{\"about\":\"</script>\"}",
                        Map.of("data/list.gz", this.list), this.card),
                world -> world.isEmpty() || world.equals("the_end") ? this.feed : null, new SomeExtras(),
                new LinkPreviews(id -> new LinkPreviews.World("overworld", "Overworld", WorldKind.LAND, new int[] {0, 0, 900},
                        LinkPreviews.Colours.USUAL,
                        (level, x, z) -> null), () -> true, () -> false), () -> this.link,
                new WebApi(() -> this.isApiOn, () -> this.rules, this::worlds, new SomeExtras()), () -> this.rules, Logger.getLogger("test"));
        this.server.moveTo(new WebAddress("127.0.0.1", 0, null));
    }

    private @NotNull List<WebApi.Shown> worlds() {
        breakOff();
        try {
            while (this.isSlow && !this.answers.await(1, TimeUnit.SECONDS)) {
                Thread.yield();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return List.of();
    }

    private void breakOff() {
        if (this.isBroken) {
            throw new NoClassDefFoundError("made up, as when somebody replaces the jar");
        }
    }

    private @Nullable MapFile read(@NotNull String path, long wanted, long has) throws IOException {
        breakOff();
        this.onRead.run();
        if (path.startsWith("tops/")) {
            return new MapFile(path.getBytes(StandardCharsets.UTF_8), false);
        }
        Path file = this.folder.resolve("map").resolve(path);
        return Files.exists(file) ? new MapFile(Files.readAllBytes(file), wanted == 5) : null;
    }

    private static byte @Nullable [] picture(@NotNull String key) {
        return key.equals("0a1b") ? "face".getBytes(StandardCharsets.UTF_8) : null;
    }

    private static @NotNull PagePart sample() throws IOException {
        return new PagePart("sample", MapServerTest.class, MapServerTest::picture);
    }

    private final class SomeExtras implements MapServer.Extras {

        @Override
        public byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) {
            return (layerId == null ? worldId : worldId + " " + layerId).getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public byte @Nullable [] icon(@NotNull String name) {
            return name.equals("shop") ? new byte[] {1} : null;
        }

        @Override
        public byte @Nullable [] appIcon() {
            return MapServerTest.this.appIcon;
        }
    }

    @AfterEach
    void stop() {
        this.answers.countDown();
        this.server.close();
        this.client.close();
    }

    private @NotNull HttpResponse<String> get(@NotNull String path, @NotNull String... headers)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + this.server.port() + path));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return this.client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void markersThatAreTheSameDoNotComeAgain() throws IOException, InterruptedException {
        HttpResponse<String> first = get("/markers.json?world=the_end");
        Assertions.assertEquals("the_end", first.body());
        String tag = first.headers().firstValue("ETag").orElseThrow();
        HttpResponse<String> again = get("/markers.json?world=the_end", "If-None-Match", tag);
        Assertions.assertEquals(304, again.statusCode());
        Assertions.assertEquals("", again.body());
        Assertions.assertEquals("the_end a", get("/markers.json?world=the_end&layer=a", "If-None-Match", tag).body(), "others do");
    }

    /** Otherwise the map would refuse everybody after a while. */
    @Test
    @Timeout(20)
    void whatNobodyTakesIsForgottenOnceTheyLeave() throws IOException, InterruptedException {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        try (Socket visitor = new Socket("127.0.0.1", this.server.port())) {
            visitor.getOutputStream().write("GET /data/0/7_7.gz?v=5 HTTP/1.1\r\nHost: a\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            Assertions.assertEquals('H', visitor.getInputStream().read(), "the answer has begun");
            Assertions.assertEquals((8 << 20) + OnTheWay.EACH, this.server.onTheWay().size());
        }
        while (this.server.onTheWay().size() > 0) {
            Thread.sleep(5);
        }
        Assertions.assertEquals("piece", get("/data/0/-1_2.gz?v=5").body());
        while (this.server.onTheWay().size() > 0) {
            Thread.sleep(5);
        }
    }

    /** Asks for a file and takes only the first letter of the answer. */
    private @NotNull Socket hold(@NotNull String path, @NotNull String visitor) throws IOException {
        Socket socket = new Socket("127.0.0.1", this.server.port());
        socket.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: a\r\nX-Forwarded-For: " + visitor + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        Assertions.assertEquals('H', socket.getInputStream().read(), "the answer has begun");
        return socket;
    }

    @Test
    @Timeout(20)
    void whoeverTakesNothingWaitsAndAllOthersDoNot() throws Exception {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        this.server.onTheWay().allow(20 << 20);
        CompletableFuture<HttpResponse<String>> next;
        try (Socket ignored = hold("/data/0/7_7.gz?v=5", "192.0.2.1")) {
            next = this.client.sendAsync(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/data/0/-1_2.gz?v=5"))
                    .header("X-Forwarded-For", "192.0.2.1").build(), HttpResponse.BodyHandlers.ofString());
            while (this.server.onTheWay().waiting() == 0) {
                Thread.sleep(5);
            }
            Assertions.assertEquals("piece", get("/data/0/-1_2.gz?v=5", "X-Forwarded-For", "192.0.2.2").body());
            Assertions.assertFalse(next.isDone());
        }
        Assertions.assertEquals("piece", next.get().body());
        while (this.server.onTheWay().size() > 0) {
            Thread.sleep(5);
        }
    }

    @Test
    @Timeout(20)
    void someWhoTakeNothingLeaveRoomForOthers() throws IOException, InterruptedException {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[2 << 20]);
        this.server.onTheWay().allow(16 << 20);
        List<Socket> sockets = new ArrayList<>();
        try {
            for (int i = 0; i < 48; i++) {
                Socket socket = new Socket("127.0.0.1", this.server.port());
                sockets.add(socket);
                socket.getOutputStream().write(("GET /data/0/7_7.gz?v=5 HTTP/1.1\r\nHost: a\r\nX-Forwarded-For: 192.0.2." + i % 12 + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            }
            Thread.sleep(300);
            Assertions.assertEquals("piece", get("/data/0/-1_2.gz?v=5", "X-Forwarded-For", "198.51.100.1").body());
        } finally {
            for (Socket socket : sockets) {
                socket.close();
            }
        }
    }

    private void waitUntilNothingIsOnTheWay() throws InterruptedException {
        while (this.server.onTheWay().size() > 0) {
            Thread.sleep(5);
        }
    }

    /** Or nobody gets the map any more after some hundred of them, until the server starts anew. */
    @Test
    void whatBreaksOffKeepsNoRoom() throws IOException, InterruptedException {
        this.isApiOn = true;
        this.isBroken = true;
        for (String path : List.of("/data/0/-1_2.gz?v=5", "/api/v1/worlds", "/api/v1/worlds")) {
            Assertions.assertEquals(500, get(path).statusCode());
            waitUntilNothingIsOnTheWay();
        }
        this.isBroken = false;
        Assertions.assertEquals("piece", get("/data/0/-1_2.gz?v=5").body());
    }

    /** What plugins take long to say counts from the beginning. */
    @Test
    void whoeverWaitsForAnAnswerOfTheApiCounts() throws IOException, InterruptedException {
        this.isApiOn = true;
        this.isSlow = true;
        CompletableFuture<HttpResponse<String>> answer = this.client.sendAsync(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/api/v1/worlds")).build(), HttpResponse.BodyHandlers.ofString());
        while (this.server.onTheWay().size() == 0) {
            Thread.sleep(5);
        }
        this.answers.countDown();
        Assertions.assertEquals(200, answer.join().statusCode());
        waitUntilNothingIsOnTheWay();
    }

    /**
     * As behind a tunnel: one who takes nothing must not hold up all others, but may not get more by asking for many at once either. Nor may a
     * program get all there is with many connections.
     */
    @Test
    void behindAProxyThatNamesNobodyEachConnectionCounts() throws IOException, InterruptedException {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        this.server.onTheWay().allow(80 << 20);
        try (Streams first = new Streams(this.server.port(), 0);
                Streams second = new Streams(this.server.port(), 0);
                Streams third = new Streams(this.server.port(), 0)) {
            first.ask(1, "/data/0/7_7.gz?v=5");
            first.headersOf(1);
            first.ask(3, "/data/0/-1_2.gz?v=5");
            while (this.server.onTheWay().waiting() == 0) {
                Thread.sleep(5);
            }
            Assertions.assertEquals("piece", get("/data/0/-1_2.gz?v=5").body());
            Assertions.assertEquals(1, this.server.onTheWay().waiting());
            // Whoever takes back what waits hears nothing, and nobody keeps it
            first.takeBack(3);
            while (this.server.onTheWay().waiting() > 0) {
                Thread.sleep(5);
            }
            Assertions.assertTrue(this.server.onTheWay().size() > 8 << 20);
            second.ask(1, "/data/0/7_7.gz?v=5");
            second.headersOf(1);
            third.ask(1, "/data/0/7_7.gz?v=5");
            while (this.server.onTheWay().waiting() == 0) {
                Thread.sleep(5);
            }
        }
        waitUntilNothingIsOnTheWay();
    }

    /** Nobody can know whether there is room later, but whoever has waited for so long gets an answer. */
    @Test
    void whoeverWaitsInVainHearsSo() throws IOException, InterruptedException {
        AtomicLong now = new AtomicLong();
        OnTheWay onTheWay = this.server.onTheWay();
        onTheWay.follow(now::get);
        onTheWay.allow(8 << 20);
        // Somebody elsewhere has all there is
        Assertions.assertTrue(onTheWay.take(new OnTheWay.Turn(new OnTheWay.Who(1, 1, false), false) {
            @Override
            void goOn() {
                Assertions.fail("it has its turn");
            }

            @Override
            void tooLate() {
                Assertions.fail("it has its turn");
            }
        }, new byte[8 << 20]));
        this.server.cutOffAfter(Duration.ofMillis(100));
        // Under another name, or nothing would change
        this.server.moveTo(new WebAddress("localhost", 0, null));
        try (Streams visitor = new Streams(this.server.port(), 1 << 16)) {
            visitor.ask(1, "/data/0/-1_2.gz?v=5");
            while (onTheWay.waiting() == 0) {
                Thread.sleep(1);
            }
            now.addAndGet(OnTheWay.PATIENCE + 1);
            Assertions.assertNotEquals(OK, visitor.headersOf(1).content()[0]);
            Assertions.assertEquals(0, onTheWay.waiting());
        }
    }

    /** Room may come free between two looks, and then nobody else would say so. */
    @Test
    void whoeverFindsRoomAtLastGoesOnAtOnce() throws IOException, InterruptedException {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        this.server.onTheWay().allow(20 << 20);
        AtomicBoolean isRead = new AtomicBoolean();
        // The clock is asked when somebody new comes, which is right before the second look
        this.server.onTheWay().follow(() -> {
            if (isRead.get()) {
                this.server.onTheWay().allow(200 << 20);
            }
            return 0;
        });
        try (Socket ignored = hold("/data/0/7_7.gz?v=5", "192.0.2.1")) {
            this.onRead = () -> isRead.set(true);
            Assertions.assertEquals(8 << 20, get("/data/0/7_7.gz?v=5", "X-Forwarded-For", "192.0.2.2").body().length());
        }
    }

    /** Or whoever takes none of them fills the memory with refusals. */
    @Test
    @Timeout(20)
    void refusalsHaveNoContent() throws IOException, InterruptedException {
        this.isApiOn = true;
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        this.server.onTheWay().allow(8 << 20);
        try (Socket ignored = hold("/data/0/7_7.gz?v=5", "192.0.2.1")) {
            HttpResponse<String> refused = get("/api/v1/worlds", "X-Forwarded-For", "192.0.2.1");
            Assertions.assertEquals(503, refused.statusCode());
            Assertions.assertEquals("", refused.body());
            Assertions.assertEquals("*", refused.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
            Assertions.assertEquals("Retry-After", refused.headers().firstValue("Access-Control-Expose-Headers").orElse(""));
            Assertions.assertEquals("30", refused.headers().firstValue("Retry-After").orElse(""));
        }
    }

    /** A page that did not come cannot ask again, and browsers never ask twice for a script. */
    @Test
    @Timeout(20)
    void thePageItselfComesAlsoWhenTheMapHasToWait() throws IOException, InterruptedException {
        Files.write(this.folder.resolve("map/0/7_7.gz"), new byte[8 << 20]);
        this.server.onTheWay().allow(12 << 20);
        try (Socket ignored = hold("/data/0/7_7.gz?v=5", "192.0.2.1")) {
            Assertions.assertEquals(200, get("/", "X-Forwarded-For", "192.0.2.2").statusCode());
            Assertions.assertEquals(200, get("/view.js", "X-Forwarded-For", "192.0.2.2").statusCode());
            // So are pictures that a page asks for only once
            this.server.show(List.of(sample()));
            Assertions.assertEquals(200, get("/icons/shop.png", "X-Forwarded-For", "192.0.2.1").statusCode());
            Assertions.assertEquals("face", get("/data/parts/sample/0a1b.png", "X-Forwarded-For", "192.0.2.1").body());
            Assertions.assertEquals(0, this.server.onTheWay().waiting());
        }
    }

    @Test
    void aPageThatOpensWhileScriptsChangeHearsOfTheNewOnes() throws IOException {
        String before = this.server.pageVersion();
        // Written while the page is being told what it has to know
        this.feed.greet("sample", () -> {
            try {
                return '"' + this.server.show(List.of(sample())).replace("\"", "") + '"';
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        try (Socket page = hold("/live", "192.0.2.1")) {
            BufferedReader news = new BufferedReader(new InputStreamReader(page.getInputStream(), StandardCharsets.UTF_8));
            String line = news.readLine();
            while (!line.equals("event: page")) {
                line = news.readLine();
            }
            Assertions.assertNotEquals(before, this.server.pageVersion());
            Assertions.assertEquals("data: " + this.server.pageVersion(), news.readLine());
        }
    }

    @Test
    void nobodyGetsAllExactHeightsAtOnce() throws IOException, InterruptedException {
        Files.writeString(this.folder.resolve("map/tops.gz"), "all");
        Assertions.assertEquals(404, get("/data/tops.gz").statusCode());
    }

    @Test
    void piecesWithAVersionAreKeptForGood() throws IOException, InterruptedException {
        HttpResponse<String> answer = get("/data/0/-1_2.gz?v=5");
        Assertions.assertEquals("piece", answer.body());
        Assertions.assertTrue(answer.headers().firstValue("Cache-Control").orElse("").contains("immutable"));
    }

    @Test
    void picturesOfModulesAreKeptForGood() throws IOException, InterruptedException {
        Assertions.assertEquals(404, get("/data/parts/sample/0a1b.png").statusCode());
        this.server.show(List.of(sample()));
        HttpResponse<String> answer = get("/data/parts/sample/0a1b.png");
        Assertions.assertEquals("face", answer.body());
        Assertions.assertEquals("image/png", answer.headers().firstValue("Content-Type").orElse(""));
        Assertions.assertTrue(keeping(answer).contains("immutable"));
        Assertions.assertTrue(keeping(get("/data/parts/sample/0a1c.png")).isEmpty());
    }

    @Test
    void chatsAndTabsSeeWhoseMapItIs() throws IOException, InterruptedException {
        Assertions.assertTrue(get("/").body().contains("<title>Map</title>"));
        Assertions.assertEquals(404, get("/server-icon.png").statusCode());
        Files.writeString(this.folder.resolve("map/server-icon.png"), "icon");
        this.card = new MapServer.Card("Tom & \"Co\" <b>", "https://map.example.com/", true, true, "", null);
        String page = get("/").body();
        Assertions.assertTrue(page.contains("<title>Tom &amp; &quot;Co&quot; &lt;b></title>"));
        Assertions.assertTrue(page.contains("content=\"https://map.example.com/preview.png\""));
        Assertions.assertTrue(page.contains("<link rel=\"icon\" href=\"server-icon.png\">"));
        Assertions.assertEquals("icon", get("/server-icon.png").body());
        // Not both pictures: the owner's is for all of the map, and a link to a place shows that place
        Assertions.assertFalse(page.contains("/preview?at="));
        String place = get("/?at=5,-6,700").body();
        Assertions.assertTrue(place.contains("/preview?at=5,-6,700\""));
        Assertions.assertFalse(place.contains("/preview.png"));
        Assertions.assertEquals(place.indexOf("og:title"), place.lastIndexOf("og:title"));
        Assertions.assertTrue(place.contains("<title>Tom &amp; &quot;Co&quot; &lt;b></title>"));
        Assertions.assertEquals(404, get("/preview.png").statusCode());
    }

    @Test
    void theOwnerHearsWhoCouldOpenIt() throws IOException, InterruptedException {
        get("/map.json");
        Assertions.assertTrue(this.server.visits().describe().startsWith("Nobody"));
        get("/");
        Assertions.assertTrue(this.server.visits().describe().startsWith("Nobody outside"));
        get("/", "X-Forwarded-For", "8.8.8.8");
        Assertions.assertEquals("It was opened from outside your network.", this.server.visits().describe());
    }

    @Test
    void thePageLoadsWhatModulesAdd() throws IOException, InterruptedException {
        String before = get("/").body();
        Assertions.assertFalse(before.contains("sample"));
        String folder = "page/" + this.server.show(List.of(sample())) + "/";
        String page = get("/").body();
        Assertions.assertFalse(before.contains(folder), "other scripts need another folder");
        Assertions.assertTrue(page.contains("\"" + folder + "city.js\""));
        Assertions.assertTrue(page.contains("src=\"" + folder + "sample/sample.js\""));
        Assertions.assertTrue(page.contains("href=\"" + folder + "sample/sample.css\""));
        Assertions.assertTrue(page.contains("href=\"" + folder + "sample/more.js\""));
        for (String file : new String[] {"sample.js", "more.js", "sample.css", "dot.svg"}) {
            HttpResponse<String> answer = get("/" + folder + "sample/" + file);
            Assertions.assertEquals(200, answer.statusCode(), file);
            Assertions.assertTrue(keeping(answer).contains("immutable"), file);
        }
        Assertions.assertEquals(404, get("/" + folder + "sample/other.js").statusCode());
        this.server.show(List.of());
        Assertions.assertEquals(before, get("/").body());
        Assertions.assertEquals(404, get("/" + folder + "sample/sample.js").statusCode());
    }

    @Test
    void aModuleHasToBringAllItNames() {
        Assertions.assertThrows(IOException.class, () -> new PagePart("lost", MapServerTest.class, key -> null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PagePart("../web", MapServerTest.class, key -> null));
    }

    @Test
    void everyWorldHasItsOwnFiles() throws IOException, InterruptedException {
        Assertions.assertEquals("end", get("/data/worlds/the_end/0/1_1.gz?v=1").body());
    }

    @Test
    void heightsOfSeveralPlacesComeTogether() throws IOException, InterruptedException {
        Assertions.assertEquals("tops/-1_2,3_-4.gz", get("/data/tops/-1_2,3_-4.gz").body());
        Assertions.assertEquals(200, get("/data/tops/1_1" + ",1_1".repeat(31) + ".gz").statusCode());
        for (String names : new String[] {"1_1" + ",1_1".repeat(32), "", "1_1,", ",1_1", "1_1,,1_1", "1"}) {
            Assertions.assertEquals(404, get("/data/tops/" + names + ".gz").statusCode(), names);
        }
    }

    @Test
    void markersAndIconsAreThere() throws IOException, InterruptedException {
        Assertions.assertEquals("the_end", get("/markers.json?world=the_end").body());
        Assertions.assertEquals("the_end my shop:a&b", get("/markers.json?world=the_end&layer=my%20shop%3Aa%26b").body());
        Assertions.assertEquals("", get("/markers.json?world=the_end&other=a").body());
        Assertions.assertEquals("image/png", get("/icons/shop.png").headers().firstValue("Content-Type").orElse(""));
        Assertions.assertEquals(404, get("/icons/other.png").statusCode());
    }

    @Test
    void theMapCanBeInstalledUnderItsTitle() throws IOException, InterruptedException {
        Assertions.assertTrue(get("/").body().contains("href=\"app.webmanifest\""));
        this.title = "The \"city\"";
        HttpResponse<String> answer = get("/app.webmanifest");
        Assertions.assertEquals("application/manifest+json", answer.headers().firstValue("Content-Type").orElse(""));
        Assertions.assertEquals("no-cache", keeping(answer));
        JsonObject app = JsonParser.parseString(answer.body()).getAsJsonObject();
        Assertions.assertEquals("The \"city\"", app.get("name").getAsString());
        Assertions.assertEquals("standalone", app.get("display").getAsString());
        // A web server in front may have the map in a folder
        Assertions.assertEquals("./", app.get("start_url").getAsString());
        JsonObject icon = app.getAsJsonArray("icons").get(0).getAsJsonObject();
        Assertions.assertEquals("512x512", icon.get("sizes").getAsString());
        Assertions.assertEquals("any maskable", icon.get("purpose").getAsString());
        Assertions.assertEquals("image/png",
                get("/" + icon.get("src").getAsString()).headers().firstValue("Content-Type").orElse(""));
    }

    @Test
    void theOwnersStyleComesAfterAllOthersAndChangesThePage() throws IOException, InterruptedException {
        this.server.show(List.of(sample()));
        String before = get("/").body();
        this.card = new MapServer.Card("Map", "", false, false, "#c { content: '\\2714 $1' }", "#102030");
        String page = get("/").body();
        Assertions.assertNotEquals(before, page);
        int own = page.indexOf("<style id=\"own\">#c { content: '\\2714 $1' }</style>");
        Assertions.assertTrue(own > page.lastIndexOf("rel=\"stylesheet\""), page);
        JsonObject app = JsonParser.parseString(get("/app.webmanifest").body()).getAsJsonObject();
        Assertions.assertEquals("#102030", app.get("background_color").getAsString());
        this.card = new MapServer.Card("Map", "", false, false, "", null);
        Assertions.assertEquals(before, get("/").body());
    }

    @Test
    void theAppTakesTheIconOfTheOwner() throws IOException, InterruptedException {
        String before = icon().get("src").getAsString();
        this.appIcon = ByteBuffer.allocate(24).putInt(16, 256).putInt(20, 256).array();
        JsonObject icon = icon();
        Assertions.assertEquals("256x256", icon.get("sizes").getAsString());
        // Nobody knows whether it bears being cut to a circle
        Assertions.assertEquals("any", icon.get("purpose").getAsString());
        Assertions.assertNotEquals(before, icon.get("src").getAsString(), "installed apps look for another address");
        Assertions.assertEquals("24", get("/app.png").headers().firstValue("Content-Length").orElse(""));
    }

    private @NotNull JsonObject icon() throws IOException, InterruptedException {
        return JsonParser.parseString(get("/app.webmanifest").body()).getAsJsonObject().getAsJsonArray("icons").get(0)
                .getAsJsonObject();
    }

    @Test
    void thePageIsSentPackedToThoseWhoTakeIt() throws IOException, InterruptedException {
        HttpResponse<String> plain = get("/view.js");
        Assertions.assertTrue(plain.body().contains("import"));
        HttpResponse<String> packed = get("/view.js", "Accept-Encoding", "gzip, br");
        Assertions.assertEquals("gzip", packed.headers().firstValue("Content-Encoding").orElse(""));
        Assertions.assertFalse(packed.body().contains("import"));
    }

    @Test
    void scriptsAreKeptForGoodUnderTheirVersion() throws IOException, InterruptedException {
        Matcher script = Pattern.compile("\"(page/[0-9a-f]+)/city\\.js\"").matcher(get("/").body());
        Assertions.assertTrue(script.find());
        HttpResponse<String> answer = get("/" + script.group(1) + "/city.js");
        Assertions.assertEquals(get("/city.js").body(), answer.body());
        Assertions.assertTrue(keeping(answer).contains("immutable"));
        Assertions.assertFalse(keeping(get("/city.js")).contains("immutable"));
        Assertions.assertFalse(keeping(get("/page/0/city.js")).contains("immutable"));
        Assertions.assertEquals("no-cache", keeping(get("/")));
        Assertions.assertEquals(404, get("/" + script.group(1) + "/none.js").statusCode());
    }

    @Test
    void filesOfTheOwnerAreGivenOutAndNothingBesideThem() throws IOException, InterruptedException {
        Path own = this.folder.resolve("settings/page/own");
        Files.createDirectories(own);
        Files.writeString(this.folder.resolve("settings/web.json"), "private");
        for (String ending : OwnFiles.ENDINGS) {
            Files.writeString(own.resolve("a." + ending), ending);
        }
        this.server.readOwnFiles(this.folder.resolve("settings"), "");
        String version = this.server.pageVersion();
        for (String ending : OwnFiles.ENDINGS) {
            HttpResponse<String> answer = get("/page/" + version + "/own/a." + ending);
            Assertions.assertEquals(ending, answer.body());
            Assertions.assertTrue(answer.headers().firstValue("Content-Type").isPresent(), ending);
            Assertions.assertTrue(keeping(answer).contains("immutable"));
            Assertions.assertEquals("max-age=10", keeping(get("/own/a." + ending)));
        }
        Files.writeString(own.resolve("later.js"), "private");
        for (String path : new String[] {"/own/later.js", "/own/A.js", "/own/", "/own/../../web.json", "/page/" + version + "/own/%2e%2e/%2e%2e/web.json",
                "/page/" + version + "/../web.json", "/own%2Fb.js", "/web.json"}) {
            int status = get(path).statusCode();
            Assertions.assertTrue(status == 404 || status == 400, path + " " + status);
        }
        Assertions.assertTrue(get("/").body().contains("const ownFiles = {\"names\":["));
        for (String asked : new String[] {"/?page=built-in", "/?at=1,2,300&page=built-in", "/?page=built-in&at=1,2,300"}) {
            Assertions.assertTrue(get(asked).body().contains("const ownFiles = {\"names\":[],"), asked);
        }
    }

    private static String keeping(HttpResponse<String> answer) {
        return answer.headers().firstValue("Cache-Control").orElse("");
    }

    @Test
    void nothingElseIsGivenOut() throws IOException, InterruptedException {
        for (String path : new String[] {"/data/chunks.gz", "/data/../secret.gz", "/data/%2e%2e/secret.gz",
                "/../settings.yml", "/settings.yml", "/paper-plugin.yml", "/data/0/", "/web",
                "/data/worlds/the_end/chunks.gz", "/data/worlds/the_end/0/../chunks.gz",
                "/data/worlds/%2e%2e/0/-1_2.gz", "/live?world=other", "/data/0/9_9.gz",
                "/data/parts/", "/data/parts/sample/0a1b.png", "/data/parts/sample/0A1B.png", "/data/parts/../secret.png",
                "/data/parts/%2e%2e/secret.png"}) {
            // The web server itself turns down addresses that try to climb out of a folder
            int status = get(path).statusCode();
            Assertions.assertTrue(status == 404 || status == 400, path + " " + status);
        }
    }

    @Test
    void theHeadersCanBeAskedForAlone() throws IOException, InterruptedException {
        HttpResponse<String> answer = this.client.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + this.server.port() + "/data/0/-1_2.gz?v=5")).HEAD().build(),
                HttpResponse.BodyHandlers.ofString());
        Assertions.assertEquals(200, answer.statusCode());
        Assertions.assertEquals("5", answer.headers().firstValue("Content-Length").orElse(""));
        Assertions.assertEquals("", answer.body());
    }

    @Test
    void nothingCanBeSent() throws IOException, InterruptedException {
        HttpRequest post = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.server.port() + "/"))
                .POST(HttpRequest.BodyPublishers.ofString("text")).build();
        Assertions.assertEquals(405, this.client.send(post, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void pagesThatLeaveAreForgotten() throws IOException, InterruptedException {
        HttpResponse<InputStream> live = this.client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        Assertions.assertEquals(1, this.feed.pages());
        live.body().close();
        while (this.feed.pages() > 0) {
            this.feed.sendPage("0");
            Thread.sleep(20);
        }
    }

    @Test
    void aBrowserThatHasThePageAlreadyGetsNothing() throws IOException, InterruptedException {
        HttpResponse<String> first = get("/");
        Assertions.assertEquals(200, first.statusCode());
        String tag = first.headers().firstValue("ETag").orElseThrow();
        Assertions.assertEquals(304, get("/", "If-None-Match", tag).statusCode());
    }

    @Test
    void thePageBringsTheFilesOfNow() throws IOException, InterruptedException {
        HttpResponse<String> first = get("/");
        Assertions.assertTrue(first.body().contains("{\"data/list.gz\":\"AQID\"}"));
        this.list = new byte[] {1, 2, 3};
        Assertions.assertEquals(first.headers().firstValue("ETag"), get("/").headers().firstValue("ETag"), "the same again");
        this.list = new byte[] {1, 2, 4};
        Assertions.assertTrue(get("/").body().contains("{\"data/list.gz\":\"AQIE\"}"));
    }

    /** Older versions of Safari let only the first script wait for view.js, so start.js starts the others after it. */
    @Test
    void scriptsThatNeedTheViewWaitForIt() throws IOException, InterruptedException {
        this.server.show(List.of(sample()));
        String page = get("/").body();
        String waiting = page.substring(page.indexOf("<template id=\"later\">"), page.indexOf("</template>"));
        for (String script : new String[] {"/where.js", "/sample/sample.js", "/search.js", "/relief.js"}) {
            Assertions.assertTrue(waiting.contains(script + "\"></script>"), script);
            Assertions.assertEquals(1, page.split(script + "\"></script>", -1).length - 1, script);
            // Sent for at once all the same
            Assertions.assertTrue(page.contains(script + "\">\n"), script);
        }
    }

    /** Measuring costs nothing until somebody does it. */
    @Test
    void whatMeasuresLoadsLater() throws IOException, InterruptedException {
        String page = get("/").body();
        Assertions.assertTrue(page.contains("id=\"ruler\""));
        Assertions.assertFalse(page.contains("measure.js"));
        int end = page.indexOf("/where.js");
        String folder = page.substring(page.lastIndexOf("page/", end), end);
        for (String file : new String[] {"measure.js", "measure-line.js", "measure-picture.js", "measure.css"}) {
            Assertions.assertEquals(200, get("/" + folder + "/" + file).statusCode(), file);
        }
    }

    @Test
    void openPagesHearTheNews() throws IOException, InterruptedException {
        this.feed.greet("sample", () -> "{\"all\":1}");
        HttpResponse<InputStream> live = this.client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live?world=the_end")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(live.body(), StandardCharsets.UTF_8))) {
            Assertions.assertEquals("retry: 5000", lines.readLine());
            this.feed.sendChange(() -> "{\"a\":1}", 7);
            Assertions.assertEquals("", lines.readLine());
            // Which scripts there are, so that a page from before an update opens again
            Assertions.assertEquals("event: page", lines.readLine());
            String scripts = lines.readLine().substring("data: ".length());
            Assertions.assertTrue(get("/").body().contains("page/" + scripts + "/"), scripts);
            Assertions.assertEquals("", lines.readLine());
            // What modules have to say comes first
            Assertions.assertEquals("event: part", lines.readLine());
            Assertions.assertEquals("data: [\"sample\",{\"all\":1}]", lines.readLine());
            Assertions.assertEquals("", lines.readLine());
            // Which version there was, so that the page finds out whether it missed something
            Assertions.assertEquals("event: version", lines.readLine());
            Assertions.assertEquals("data: 0", lines.readLine());
            Assertions.assertEquals("", lines.readLine());
            Assertions.assertEquals("event: change", lines.readLine());
            Assertions.assertEquals("data: {\"a\":1}", lines.readLine());
        }
    }

    @Test
    void chatsHearOfThePlaceInTheAddress() throws IOException, InterruptedException {
        String own = "http://127.0.0.1:" + this.server.port() + "/preview?at=";
        Assertions.assertTrue(get("/?at=5,-6,700,48,30").body().contains("og:image\" content=\"" + own + "5,-6,700,48,30\""));
        Assertions.assertTrue(get("/?sharp=1&at=5%2C-6%2C700").body().contains("X 5  Z -6"));
        Assertions.assertTrue(get("/").body().contains("og:image\" content=\"" + own + "\""));
        this.link = "https://map.example.com/city?at=1,2,3";
        Assertions.assertTrue(get("/?at=5,6,700").body().contains("content=\"https://map.example.com/city/preview?at=5,6,700\""));
        for (String bad : new String[] {"/?at=%22%3E%3Cscript%3E", "/?at=1,2"}) {
            Assertions.assertEquals(200, get(bad).statusCode());
            Assertions.assertFalse(get(bad).body().contains("og:image"), bad);
        }
    }

    @Test
    void aPreviewIsAPicture() throws IOException, InterruptedException {
        HttpResponse<String> answer = get("/preview?at=5,6,150");
        Assertions.assertEquals(200, answer.statusCode());
        Assertions.assertEquals("image/png", answer.headers().firstValue("Content-Type").orElse(""));
        Assertions.assertEquals("image/jpeg", get("/preview?at=5,6,3000").headers().firstValue("Content-Type").orElse(""));
        Assertions.assertEquals(404, get("/preview?at=../../secret").statusCode());
    }

    @Test
    void otherWebsitesAndSearchEnginesDoWhatTheOwnerWants() throws IOException, InterruptedException {
        HttpResponse<String> open = get("/");
        Assertions.assertTrue(open.headers().firstValue("Content-Security-Policy").isEmpty());
        Assertions.assertTrue(open.headers().firstValue("X-Robots-Tag").isEmpty());
        String tag = open.headers().firstValue("ETag").orElseThrow();
        Assertions.assertEquals(304, get("/", "If-None-Match", tag).statusCode());
        this.rules = new WebRules(false, WebRules.framing(List.of("https://forum.example.com/map/", "*.Example.org", "a; script-src *")), 1, 100,
                Set.of(), Proxies.NONE);
        HttpResponse<String> closed = get("/", "If-None-Match", tag);
        Assertions.assertEquals(200, closed.statusCode(), "or a browser would go on with what it has");
        Assertions.assertEquals("frame-ancestors 'self' https://forum.example.com *.example.org",
                closed.headers().firstValue("Content-Security-Policy").orElse(""));
        Assertions.assertEquals("noindex", closed.headers().firstValue("X-Robots-Tag").orElse(""));
        Assertions.assertTrue(get("/map.json").headers().firstValue("Content-Security-Policy").isEmpty());
        // So many pages may be open already
        this.feed.open();
        Assertions.assertEquals(503, get("/live").statusCode());
    }

    @Test
    void namesThatAreNoneOpenTheMapToNobody() {
        Assertions.assertEquals("", WebRules.framing(List.of()));
        Assertions.assertEquals("frame-ancestors 'self'", WebRules.framing(List.of("not a website")));
        Assertions.assertEquals("frame-ancestors 'self' *", WebRules.framing(List.of("*")));
    }

    /** All news are one packed stream, and each has to arrive at once. */
    @Test
    void newsArePackedForThoseWhoTakeIt() throws IOException, InterruptedException {
        HttpResponse<InputStream> live = this.client.send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + this.server.port() + "/live")).header("Accept-Encoding", "gzip, br").build(),
                HttpResponse.BodyHandlers.ofInputStream());
        Assertions.assertEquals("gzip", live.headers().firstValue("Content-Encoding").orElse(""));
        try (InputStream news = new GZIPInputStream(live.body())) {
            for (int i = 1; i <= 3; i++) {
                String change = "{\"a\":" + i + "}";
                this.feed.sendChange(() -> change, i);
                StringBuilder heard = new StringBuilder();
                while (!heard.toString().endsWith("event: change\ndata: " + change + "\n\n")) {
                    int next = news.read();
                    Assertions.assertTrue(next >= 0, "ended after " + heard);
                    heard.append((char) next);
                }
            }
            this.feed.closeAll();
            // Fails when the end is not a whole one
            Assertions.assertEquals(0, news.readAllBytes().length);
        }
    }

    @Test
    void whatIsTheSameIsNotSentAgain() throws IOException, InterruptedException {
        for (String path : new String[] {"/markers.json?world=a", "/map.json", "/app.webmanifest"}) {
            String tag = get(path).headers().firstValue("ETag").orElseThrow();
            Assertions.assertEquals(304, get(path, "If-None-Match", tag).statusCode());
            Assertions.assertEquals(304, get(path, "If-None-Match", "W/" + tag).statusCode());
        }
        // Both have the same hash code
        String other = get("/markers.json?world=ak").headers().firstValue("ETag").orElseThrow();
        Assertions.assertEquals("c-", get("/markers.json?world=c-", "If-None-Match", other).body());
    }
}
