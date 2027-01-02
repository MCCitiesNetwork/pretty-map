package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.settings.LayerSettings;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MarkerNewsTest {

    private static final Key CITY = Key.key("overworld");
    private static final Key NETHER = Key.key("the_nether");

    private final MarkerBook book = new MarkerBook();
    private final MarkerNews news = new MarkerNews(this.book, Logger.getLogger("test"));
    private final LiveFeed feed = new LiveFeed();
    private final FeedPage page = new FeedPage(this.feed);
    private MarkerLayer shops;

    private static @NotNull Marker marker(double x) {
        return Marker.point(x, 64, 0).label("Shop").build();
    }

    @BeforeEach
    void open() {
        this.news.open("overworld", this.feed);
        this.shops = this.book.layer("test:shops", "Shops");
        this.shops.put(CITY, "a", marker(1));
        this.news.run();
        this.page.heard();
    }

    /** The changes since the last time. */
    private @NotNull List<JsonObject> changes() {
        this.news.run();
        return this.page.heard().stream().map(text -> JsonParser.parseString(text.substring("markers ".length()))
                .getAsJsonObject()).toList();
    }

    private static @NotNull List<String> ids(@NotNull JsonObject layer, @NotNull String list) {
        JsonArray all = layer.getAsJsonArray(list);
        return all.asList().stream().map(one -> one.isJsonObject() ? one.getAsJsonObject().get("id").getAsString()
                : one.getAsString()).sorted().toList();
    }

    private static @NotNull JsonObject onlyLayer(@NotNull JsonObject change) {
        Assertions.assertEquals(1, change.getAsJsonArray("layers").size());
        return change.getAsJsonArray("layers").get(0).getAsJsonObject();
    }

    @Test
    void onlyWhatIsDifferentIsSent() {
        this.shops.put(CITY, "a", marker(1));
        Assertions.assertEquals(List.of(), changes(), "the same marker again");
        this.shops.put(CITY, "b", marker(2));
        this.shops.put(CITY, "b", marker(3));
        List<JsonObject> changes = changes();
        Assertions.assertEquals(1, changes.size());
        Assertions.assertEquals(List.of("b"), ids(onlyLayer(changes.getFirst()), "put"));
        Assertions.assertTrue(changes.getFirst().toString().contains("[3,64,0]"));
        this.shops.replaceAll(CITY, Map.of("b", marker(3), "c", marker(4)));
        JsonObject layer = onlyLayer(changes().getFirst());
        Assertions.assertEquals(List.of("c"), ids(layer, "put"));
        Assertions.assertEquals(List.of("a"), ids(layer, "gone"));
    }

    @Test
    void everyChangeFollowsTheOneBefore() {
        this.shops.remove(CITY, "a");
        JsonObject first = changes().getFirst();
        this.shops.setOrder(3);
        Assertions.assertEquals(List.of(), changes(), "nobody sees an empty layer");
        this.shops.put(CITY, "a", marker(1));
        JsonObject second = changes().getFirst();
        Assertions.assertEquals(first.get("to"), second.get("from"));
        Assertions.assertEquals(3, onlyLayer(second).get("order").getAsInt());
    }

    @Test
    void otherWorldsHearNothing() {
        this.shops.put(NETHER, "a", marker(1));
        Assertions.assertEquals(List.of(), changes());
    }

    @Test
    void aDeletedLayerTakesItsMarkersWithIt() {
        this.book.deleteLayers(id -> id.startsWith("test:"));
        JsonObject change = changes().getFirst();
        Assertions.assertEquals(List.of("test:shops"), ids(change, "goneLayers"));
        this.shops.put(CITY, "late", marker(1));
        Assertions.assertEquals(List.of(), changes());
        // The same id again is a new layer, even within the same second
        this.book.layer("test:shops", "Shops").put(CITY, "b", marker(1));
        changes();
        this.book.deleteLayers(id -> true);
        this.book.layer("test:shops", "Shops").put(CITY, "c", marker(1));
        change = changes().getFirst();
        Assertions.assertEquals(List.of("test:shops"), ids(change, "goneLayers"));
        Assertions.assertEquals(List.of("c"), ids(onlyLayer(change), "put"));
    }

    private static @NotNull String unpacked(byte @NotNull [] packed) throws IOException {
        return new String(Pack.unzip(packed), StandardCharsets.UTF_8);
    }

    @Test
    void theOwnerDecidesHowALayerLooks() throws IOException {
        this.news.showLayers(Map.of("test:shops", new LayerSettings("Markets", 7, "on-click")));
        JsonObject layer = onlyLayer(changes().getFirst());
        Assertions.assertEquals("Markets", layer.get("name").getAsString());
        Assertions.assertEquals(7, layer.get("order").getAsInt());
        Assertions.assertFalse(layer.get("shown").getAsBoolean());
        Assertions.assertEquals(List.of(), ids(layer, "put"), "the markers are the same");
        this.shops.setName("Shops of today");
        Assertions.assertEquals(List.of(), changes(), "the owner's name counts more");
        this.news.showLayers(Map.of());
        layer = onlyLayer(changes().getFirst());
        Assertions.assertEquals("Shops of today", layer.get("name").getAsString());
        Assertions.assertTrue(layer.get("shown").getAsBoolean());
        this.news.showLayers(Map.of());
        Assertions.assertEquals(List.of(), changes());
    }

    @Test
    void aLayerThatNobodyMaySeeNeverLeavesTheServer() throws IOException {
        this.news.showLayers(Map.of("test:shops", new LayerSettings(null, null, "never")));
        // Also before pages hear of it
        Assertions.assertFalse(unpacked(this.news.all("overworld")).contains("Shop"));
        Assertions.assertFalse(unpacked(this.news.layer("overworld", "test:shops")).contains("Shop"));
    }

    @Test
    void aHiddenLayerComesBackWithAllThatHappenedMeanwhile() throws IOException {
        this.shops.put(NETHER, "n", marker(9));
        changes();
        this.news.showLayers(Map.of("test:shops", new LayerSettings(null, null, "never")));
        JsonObject change = changes().getFirst();
        Assertions.assertEquals(List.of("test:shops"), ids(change, "goneLayers"));
        Assertions.assertTrue(change.getAsJsonArray("layers").isEmpty());
        this.shops.put(CITY, "b", marker(2));
        this.shops.remove(CITY, "a");
        Assertions.assertEquals(List.of(), changes(), "pages must not hear of it at all");
        this.news.showLayers(Map.of());
        JsonObject back = changes().getFirst();
        Assertions.assertEquals(change.get("to"), back.get("from"));
        Assertions.assertEquals(List.of("b"), ids(onlyLayer(back), "put"));
        Assertions.assertTrue(unpacked(this.news.all("overworld")).contains("\"b\""));
        // Deleted while hidden, there is nothing to tell
        this.news.showLayers(Map.of("test:shops", new LayerSettings(null, null, "never")));
        changes();
        this.book.deleteLayers(id -> true);
        Assertions.assertEquals(List.of(), changes());
    }

    @Test
    void newPagesLoadEverything() throws IOException {
        this.shops.put(CITY, "b", marker(2));
        this.news.run();
        String greeting = new FeedPage(this.feed).heard().getLast();
        JsonObject all = JsonParser.parseString(new String(Pack.unzip(this.news.all("overworld")),
                StandardCharsets.UTF_8)).getAsJsonObject();
        Assertions.assertEquals("markers {\"to\":" + all.get("to") + "}", greeting);
        Assertions.assertEquals(List.of("a", "b"), ids(onlyLayer(all), "put"));
        Assertions.assertTrue(new String(Pack.unzip(this.news.all("other")), StandardCharsets.UTF_8)
                .contains("\"layers\":[]"));
    }

    private static @NotNull JsonObject read(byte @NotNull [] packed) throws IOException {
        return JsonParser.parseString(new String(Pack.unzip(packed), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void largeHiddenLayersComeWhenSomebodyAsks() throws IOException {
        IntStream.range(0, 200).forEach(i -> this.shops.put(CITY, "m" + i, marker(i)));
        this.news.run();
        Assertions.assertEquals(201, ids(onlyLayer(read(this.news.all("overworld"))), "put").size());
        this.shops.setShownAtFirst(false);
        this.news.run();
        JsonObject head = onlyLayer(read(this.news.all("overworld")));
        Assertions.assertEquals(List.of(), ids(head, "put"));
        Assertions.assertEquals(201, head.get("count").getAsInt());
        Assertions.assertEquals(201, ids(onlyLayer(read(this.news.layer("overworld", "test:shops"))), "put").size());
        this.shops.remove(CITY, "a");
        JsonObject change = changes().getLast();
        Assertions.assertEquals(200, onlyLayer(change).get("count").getAsInt());
        JsonObject whole = read(this.news.layer("overworld", "test:shops"));
        Assertions.assertEquals(200, ids(onlyLayer(whole), "put").size(), "not the one from before the change");
        Assertions.assertEquals(change.get("to"), whole.get("to"));
        Assertions.assertEquals(List.of("test:shops"), ids(read(this.news.layer("the_nether", "test:shops")), "goneLayers"));
    }

    @Test
    void smallHiddenLayersComeAtOnce() throws IOException {
        this.shops.setShownAtFirst(false);
        this.news.run();
        Assertions.assertEquals(List.of("a"), ids(onlyLayer(read(this.news.all("overworld"))), "put"));
    }

    @Test
    void aCrowdOfChangesIsLoadedAndNotSent() {
        IntStream.range(0, 2_000).forEach(i -> this.shops.put(CITY, "m" + i, marker(i)));
        Assertions.assertFalse(changes().getFirst().has("layers"));
    }

    @Test
    void pagesHearOfLayersWhoseNamesAlwaysShow() {
        Assertions.assertTrue(changes().isEmpty());
        this.shops.setNamesShown(true);
        JsonObject layer = changes().getFirst().getAsJsonArray("layers").get(0).getAsJsonObject();
        Assertions.assertTrue(layer.get("names").getAsBoolean());
        Assertions.assertEquals(0, layer.getAsJsonArray("put").size());
        this.shops.setNamesShown(false);
        Assertions.assertFalse(changes().getFirst().getAsJsonArray("layers").get(0).getAsJsonObject().has("names"));
    }

    @Test
    void afterItsEndItKeepsNoMarkersAndNoFeeds() throws IOException {
        this.news.close();
        this.shops.put(CITY, "b", marker(2));
        this.news.open("overworld", this.feed);
        this.news.run();
        Assertions.assertEquals(List.of(), this.page.heard());
        Assertions.assertFalse(unpacked(this.news.all("overworld")).contains("Shop"));
    }
}
