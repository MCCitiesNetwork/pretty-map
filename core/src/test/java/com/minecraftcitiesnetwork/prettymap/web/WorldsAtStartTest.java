package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.StartSettings;
import com.minecraftcitiesnetwork.prettymap.settings.TestSettings;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** A page learns only once which worlds there are, so it must not hear of a few of them while the server starts. */
@Timeout(30)
class WorldsAtStartTest {

    private static final int RADIUS = 16;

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
    private PrettyMap map;

    @BeforeEach
    void start() throws IOException {
        SmallMap.writePack(this.folder.resolve("pack"));
        PrettyMapSettings settings = TestSettings.with(List.of(wanted("city"), wanted("nether")),
                Map.of("title", "Map", "address", "127.0.0.1", "port", freePort(), "core-percent", 100));
        this.map = new PrettyMap(new AtomicReference<>(settings), this.folder.resolve("map"), this.folder,
                new PrettyMap.Surroundings(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), null, () -> false), new Nothing(),
                Logger.getLogger("test"));
        this.map.start(List.of());
    }

    private static int freePort() throws IOException {
        try (ServerSocket any = new ServerSocket(0)) {
            return any.getLocalPort();
        }
    }

    @AfterEach
    void stop() {
        if (this.map != null) {
            this.map.close();
        }
    }

    private static @NotNull WorldSettings wanted(@NotNull String name) {
        return new WorldSettings(name, name, 0, 0, RADIUS, 0, null, null);
    }

    private void add(@NotNull String name, int place) throws IOException {
        this.map.add(world(name, RADIUS), new PrettyMap.Wish(place, wanted(name)), LiveChunks.NONE);
    }

    private @NotNull MapWorld world(@NotNull String name, int radius) {
        return new MapWorld(name, this.folder.resolve(name), new MapArea(0, 0, radius, 63), WorldKind.LAND);
    }

    private @NotNull List<String> worlds() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            String about = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.map.port() + "/map.json")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            return StreamSupport.stream(JsonParser.parseString(about).getAsJsonObject().getAsJsonArray("worlds").spliterator(), false)
                    .map(JsonElement::getAsJsonObject).map(world -> world.get("id").getAsString()).toList();
        }
    }

    private void waitFor(@NotNull List<String> wanted) throws IOException, InterruptedException {
        while (!worlds().equals(wanted)) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    private void waitUntilOpen(@NotNull String name) throws InterruptedException {
        while (!this.map.isOpen(name)) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    @Test
    void pagesWaitForAllThatAreOnTheirWay() throws IOException, InterruptedException {
        this.map.expect(List.of("city", "nether"));
        add("nether", 1);
        waitUntilOpen("nether");
        Assertions.assertEquals(List.of(), worlds());
        add("city", 0);
        waitFor(List.of("city", "nether"));
    }

    @Test
    void aWorldGoesAndComesBack() throws IOException, InterruptedException {
        this.map.expect(List.of("city", "nether"));
        add("city", 0);
        add("nether", 1);
        waitFor(List.of("city", "nether"));
        this.map.remove("nether");
        Assertions.assertFalse(this.map.isOpen("nether"));
        waitFor(List.of("city"));
        add("nether", 1);
        waitFor(List.of("city", "nether"));
    }

    @Test
    void anotherAreaCountsAsSoonAsItIsOpen() throws IOException, InterruptedException {
        add("city", 0);
        waitUntilOpen("city");
        Assertions.assertFalse(this.map.shows("city", 300, 0));
        this.map.add(world("city", 400), new PrettyMap.Wish(0, wanted("city")), LiveChunks.NONE);
        Assertions.assertTrue(this.map.isOpen("city"), "pages keep the one before");
        while (!this.map.shows("city", 300, 0)) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        // Nothing is drawn, so nothing would be lost
        Assertions.assertEquals(0, this.map.lostBy(world("city", RADIUS)));
        Assertions.assertEquals(world("city", RADIUS), this.map.withoutLoss(world("city", RADIUS), 0));
    }

    /** Version 0.1.5 drew 40,000 blocks to each side and told nobody, whatever the settings said. */
    @Test
    void aMapThatWasCutGrowsOnlyOnceItsOwnerHasHeardOfIt() throws IOException {
        Path drawn = Files.createDirectories(this.folder.resolve("map"));
        Files.writeString(drawn.resolve("area.txt"), "0 0 40000 0\n");
        Assertions.assertEquals(world("city", 40_000), this.map.withoutLoss(world("city", 60_000), 0));
        Assertions.assertEquals(world("city", 40_000).area(), this.map.areaBefore(world("city", 30_000_000), 0));
        String said = PrettyMap.aboutGrowth(world("city", 40_000).area(), world("city", 60_000).area());
        for (String part : new String[] {"40,000", "60,000", "13 GB"}) {
            Assertions.assertTrue(said.contains(part), part + " in: " + said);
        }
        // Somebody has changed the settings since
        Files.writeString(drawn.resolve("area.txt"), "0 0 5000 0\n");
        Assertions.assertEquals(world("city", 60_000), this.map.withoutLoss(world("city", 60_000), 0));
    }

    /** What a page would hear: the names of all worlds, and how each opens. */
    private @NotNull String names() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            JsonElement about = JsonParser.parseString(client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.map.port()
                    + "/map.json")).build(), HttpResponse.BodyHandlers.ofString()).body());
            return StreamSupport.stream(about.getAsJsonObject().getAsJsonArray("worlds").spliterator(), false).map(JsonElement::getAsJsonObject)
                    .map(world -> world.get("id").getAsString() + " " + world.get("name").getAsString() + " " + world.get("start").getAsJsonArray().get(0)
                            + " " + world.get("globe") + (world.has("startsFlying") ? " flying" : "")).toList().toString();
        }
    }

    @Test
    void settingsFindTheirWorldWhereverItStandsInTheList() throws IOException, InterruptedException {
        this.map.expect(List.of("city", "nether"));
        add("city", 0);
        add("nether", 1);
        waitFor(List.of("city", "nether"));
        StartSettings start = new StartSettings(7, 0, 10, "free-flight");
        this.map.showSettings(Map.of("nether", new PrettyMap.Wish(0, new WorldSettings("nether", "Below", 0, 0, RADIUS, 0, "whole", start)),
                "city", new PrettyMap.Wish(1, wanted("city")), "gone", new PrettyMap.Wish(2, wanted("gone"))));
        Assertions.assertEquals("[nether Below 7 \"whole\" flying, city city 0 null]", names());
    }

    @Test
    void oneThatCannotBeReadHoldsUpNobody() throws IOException, InterruptedException {
        // A folder where a file should be
        Files.createDirectories(this.folder.resolve("map/chunks.gz/in-the-way"));
        this.map.expect(List.of("city", "nether"));
        add("city", 0);
        add("nether", 1);
        waitFor(List.of("nether"));
    }

    /** Paper never lets go of a plugin that somebody reloads, and other plugins may keep a feed. Neither may keep the whole map. */
    @Test
    void aClosedMapIsGoneThoughSomebodyStillHasItsFeed() throws IOException, InterruptedException {
        LiveFeed feed = this.map.add(world("city", RADIUS), new PrettyMap.Wish(0, wanted("city")), LiveChunks.NONE);
        waitUntilOpen("city");
        this.map.showSettings(Map.of("city", new PrettyMap.Wish(0, wanted("city"))));
        WeakReference<PrettyMap> closed = new WeakReference<>(this.map);
        this.map.close();
        this.map = null;
        while (closed.get() != null) {
            System.gc();
            TimeUnit.MILLISECONDS.sleep(20);
        }
        Assertions.assertFalse(feed.isWatched());
    }
}
