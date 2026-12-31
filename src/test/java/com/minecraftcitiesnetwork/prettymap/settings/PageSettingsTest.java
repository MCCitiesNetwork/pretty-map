package com.minecraftcitiesnetwork.prettymap.settings;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PageSettingsTest {

    @TempDir
    private Path folder;
    private SettingsLoader loader;

    @BeforeEach
    void start() throws IOException {
        this.loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        this.loader.load();
    }

    /** What pages hear of this file. */
    private @NotNull JsonObject heard(@NotNull String page) throws IOException {
        Files.writeString(this.folder.resolve("settings/page.yml"), page);
        return PageNews.of(this.loader.load().page());
    }

    private @NotNull JsonObject heardOfWorld(@NotNull String settings) throws IOException {
        Files.writeString(this.folder.resolve("settings/worlds.yml"), "worlds:\n  - world: city\n" + settings.indent(4));
        JsonObject json = new JsonObject();
        PageNews.add(json, this.loader.load().worlds().getFirst());
        return json;
    }

    @Test
    void pagesHearNothingNewWhenAllIsAsUsual() throws IOException {
        List<String> always = List.of("copyCoordinatesAs", "iconNames", "iconNamesSide", "onlyFlat", "timeOfDay", "title");
        Assertions.assertEquals(always, PageNews.of(this.loader.load().page()).keySet().stream().sorted().toList());
        Assertions.assertEquals(always, heard("title: Map").keySet().stream().sorted().toList(), "a file from before");
        Assertions.assertEquals(new JsonObject(), heardOfWorld(""));
    }

    @Test
    void whatTheOwnerWantsArrives() throws IOException {
        Assertions.assertEquals(JsonParser.parseString("""
                {"title": "Map", "onlyFlat": false, "timeOfDay": "day", "iconNames": "hover", "iconNamesSide": "above",
                "copyCoordinatesAs": "{x} ~ {z}", "copyHeightsAs": "/tp {x} {y} {z}", "theme": "dark", "accent": "#ff6600",
                "accentDark": "#ffaa77", "website": "https://example.com/map", "logo": "town", "hide": ["clock", "time-of-day"],
                "layers": {":lines": {"show": "never"}, ":players": {"name": "People", "order": 3, "show": "on-click"}, ":under-roofs": {"show": "never"}},
                "nightBrightness": 150, "lampColour": "#ffffff", "contourStep": 10,
                "heightColours": ["#000001", "#000002", "#000003", "#000004", "#000005"], "heightRange": 100,
                "steepest": 60, "cameraUnderRoofs": true, "wheelSpeed": 200, "iconSize": 75, "nameSize": 125, "detail": "low"}"""), heard("""
                title: Map
                theme: Dark
                accent-colour: '#FF6600'
                accent-colour-dark: '#ffaa77'
                website: example.com/map
                logo: town.png
                hide: [clock, Time-of-day, clock, everything]
                layers:
                  ':lines': {show: never}
                  :players: {name: People, order: 3, show: on-click}
                  ':under-roofs': {show: never}
                  ':secret': {show: never}
                  prettymap:chestshop.shops:
                    name: Markets
                copy-heights-as: '/tp {x} {y} {z}'
                night-brightness: 150
                lamp-colour: '#ffffff'
                contour-step: 10
                height-colours: ['#000001', '#000002', '#000003', '#000004', '#000005']
                height-range: 100
                steepest: 60
                camera-under-roofs: true
                wheel-speed: 900
                icon-size: 10
                name-size: 125
                detail: low
                """));
        LayerSettings shops = this.loader.load().page().layers().get("prettymap:chestshop.shops");
        Assertions.assertEquals(new LayerSettings("Markets", null, null), shops);
    }

    @Test
    void whatMakesNoSenseIsAsUsual() throws IOException {
        JsonObject usual = heard("title: Map");
        Assertions.assertEquals(usual, heard("""
                title: Map
                theme: pink
                accent-colour: red
                website: 'my server'
                logo: ../secret
                hide: everything
                layers: {':lines': {}, ':sea': {show: sometimes}}
                copy-heights-as: '{x} {z}'
                night-brightness: -5
                lamp-colour: '#12345'
                contour-step: 0
                height-colours: ['#000001', '#000002']
                steepest: 90
                detail: high
                """));
        Assertions.assertEquals("https://javascript:alert(1)", heard("title: Map\nwebsite: javascript:alert(1)").get("website").getAsString());
    }

    @Test
    void aWorldHasItsOwnLook() throws IOException {
        Assertions.assertEquals(JsonParser.parseString("""
                {"sky": "#102030", "brightness": 150, "haze": 25, "nearest": 100, "farthest": 100}"""), heardOfWorld("""
                sky: '#102030'
                brightness: 400
                haze: 1
                nearest: 100
                farthest: 50
                """));
        Assertions.assertEquals(new JsonObject(), heardOfWorld("globe: part\nfarthest: 500\nsky: blue"));
        heardOfWorld("start: {turn: -90, blocks: 200}");
        WorldSettings world = this.loader.load().worlds().getFirst();
        Assertions.assertArrayEquals(new int[] {0, 0, 200, 0, 270}, world.start().numbers(world));
    }

    @Test
    void theOwnersStyleCannotEndItself() throws IOException {
        Assertions.assertEquals("", this.loader.load().style());
        Path file = this.folder.resolve("settings/style.css");
        Files.writeString(file, "@import url(//example.com/a.css);\n#c { content: '</STYLE><script>' }");
        Assertions.assertEquals("#c { content: '<\\/STYLE><script>' }", this.loader.load().style());
        Files.writeString(file, "/**/".repeat(300_000));
        String said = Assertions.assertThrows(IOException.class, this.loader::load).getMessage();
        Assertions.assertTrue(said.contains("style.css"), said);
    }

    @Test
    void aColourIsLightEnoughForTheDarkTheme() {
        Assertions.assertTrue(Written.contrast(Integer.parseInt(Written.readableInTheDark("#0063c0").substring(1), 16), 0x1C1D21) >= 7);
        Assertions.assertEquals("#ffff00", Written.readableInTheDark("#ffff00"), "light enough as it is");
        Assertions.assertTrue(Written.contrast(Integer.parseInt(Written.readableInTheDark("#000000").substring(1), 16), 0x1C1D21) >= 7);
        Assertions.assertEquals(21, Written.contrast(0, 0xFFFFFF), .01);
    }
}
