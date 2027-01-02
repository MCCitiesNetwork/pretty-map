package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.build.DrawingRules;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import com.minecraftcitiesnetwork.prettymap.web.WebRules;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsLoaderTest {

    private static final Set<BlockDetail.Kind> ALL = DrawingRules.USUAL.details();

    @TempDir
    private Path folder;

    @Test
    void itemsShowSkinsAlsoWithoutPlacedHeads() throws IOException {
        Assertions.assertNotEquals(SkinWebsites.NONE, TestSettings.with(List.of(), Map.of("player-heads", false)).server().skinWebsites());
    }

    @Test
    void theFileThatComesWithThePluginIsValidAndDownloadsNothing() throws IOException {
        PrettyMapSettings settings = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test")).load();
        Assertions.assertFalse(settings.server().acceptMojangDownload());
        Assertions.assertEquals(3000, settings.worlds().getFirst().radius());
        Assertions.assertEquals(new WebAddress("0.0.0.0", 8110, null), settings.web().webAddress());
        Assertions.assertEquals(List.of(), settings.server().resourcePacks());
        Assertions.assertEquals(List.of("map"), settings.server().aliases());
    }

    @Test
    void theFirstFileHasTheWorldOfTheServer() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        Assertions.assertTrue(loader.writeFirst("it's $1", -40, 200, 1500));
        Assertions.assertEquals(List.of(new WorldSettings("it's $1", "Overworld", -40, 200, 1500, 0, null, null)), loader.load().worlds());
        Assertions.assertTrue(Files.readString(this.folder.resolve("settings/worlds.yml")).contains("minecraft:the_nether"));
        Assertions.assertFalse(loader.writeFirst("other", 0, 0, 10));
        Assertions.assertEquals("it's $1", loader.load().worlds().getFirst().world(), "a file that is there stays");
    }

    @Test
    void placesMayLieInTheMiddleOfABlock() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Files.writeString(this.folder.resolve("settings/worlds.yml"), """
                worlds:
                  - {world: a, middle-x: 0.5, middle-z: -0.5, radius: 1000.5, radius-z: 500.5, start: {x: 7.5, z: -7.5}}
                  - {world: b, middle-x: 12.0, middle-z: -3, radius: 200}
                """);
        List<WorldSettings> worlds = loader.load().worlds();
        Assertions.assertEquals(new WorldSettings("a", null, 0, -1, 1001, 501, null, new StartSettings(7, -8, 0, null)), worlds.getFirst(),
                "the block it lies in, and no less land than asked for");
        Assertions.assertEquals(new WorldSettings("b", null, 12, -3, 200, 0, null, null), worlds.getLast());
        Files.writeString(this.folder.resolve("settings/worlds.yml"), "worlds: [{world: a, middle-x: east}]");
        Assertions.assertThrows(IOException.class, loader::load);
    }

    @Test
    void aWorldIsAsLargeAsTheOwnerWants() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Files.writeString(this.folder.resolve("settings/worlds.yml"), "worlds: [{world: earth, radius: 98304, radius-z: 49152}, {world: round, radius: 250000}]");
        List<WorldSettings> worlds = loader.load().worlds();
        Assertions.assertEquals(List.of(98_304, 49_152, 250_000, 0),
                List.of(worlds.getFirst().radius(), worlds.getFirst().radiusZ(), worlds.getLast().radius(), worlds.getLast().radiusZ()));
    }

    @Test
    void theCommandHasTheNamesTheOwnerWants() throws IOException {
        Assertions.assertEquals(List.of("karte", "worldmap"), aliases("['/Karte', world map, karte, '']"));
        Assertions.assertEquals(List.of(), aliases("[]"));
        // As in a file from before there were any
        Path file = this.folder.resolve("settings/server.yml");
        Files.writeString(file, Files.readString(file).replaceFirst("(?s)aliases:.*", ""));
        Assertions.assertEquals(List.of("map"), new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test")).load().server().aliases());
    }

    @Test
    void startsWithWhatItCameWithWhenTheFolderIsClosed() throws IOException {
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(message -> warnings.add(message.getMessage()) && false);
        Assumptions.assumeTrue(this.folder.toFile().setWritable(false) && !Files.isWritable(this.folder));
        try {
            Assertions.assertEquals(List.of("map"), new SettingsLoader(new PluginFolder(this.folder), logger).load().server().aliases());
        } finally {
            Assertions.assertTrue(this.folder.toFile().setWritable(true));
        }
        Assertions.assertTrue(warnings.stream().anyMatch(warning -> warning.contains("no permission to write")), warnings.toString());
    }

    @Test
    void aFileThatCannotBeReadIsNotReplacedByWhatItCameWith() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        File file = this.folder.resolve("settings/web.yml").toFile();
        Assumptions.assumeTrue(file.setReadable(false) && !Files.isReadable(file.toPath()));
        Assertions.assertThrows(IOException.class, loader::load);
    }

    @Test
    void aMistakeSaysInWhichFileItIs() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Files.writeString(this.folder.resolve("settings/worlds.yml"), "world: city");
        Assertions.assertThrows(IOException.class, loader::load, "a world that nobody chose would cost the map");
        Files.delete(this.folder.resolve("settings/worlds.yml"));
        for (String mistake : List.of("title: [", "title: {a: 1}\nonly-flat: maybe")) {
            Files.writeString(this.folder.resolve("settings/page.yml"), mistake);
            String said = Assertions.assertThrows(IOException.class, loader::load).getMessage();
            Assertions.assertTrue(said.contains("page.yml"), said);
        }
        Files.writeString(this.folder.resolve("settings/page.yml"), "title: Map\nhide: [clock\nonly-flat: true\n");
        String said = Assertions.assertThrows(IOException.class, loader::load).getMessage();
        Assertions.assertTrue(said.contains("page.yml: line 3 or just above it, "), said);
    }

    private @NotNull List<String> aliases(@NotNull String written) throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Path file = this.folder.resolve("settings/server.yml");
        Files.writeString(file, Files.readString(file).replaceFirst("(?s)aliases:.*", "aliases: " + written + "\n"));
        return loader.load().server().aliases();
    }

    @Test
    void theLinkIsWhatABrowserCanOpen() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        Assertions.assertEquals("", loader.load().web().link());
        Path file = this.folder.resolve("settings/web.yml");
        String own = Files.readString(file);
        Files.writeString(file, own.replace("link: ''", "link: ' map.example.com '"));
        Assertions.assertEquals("https://map.example.com", loader.load().web().link());
        Files.writeString(file, own.replace("link: ''", "link: http://10.0.0.1:8110"));
        Assertions.assertEquals("http://10.0.0.1:8110", loader.load().web().link());
        // The map's own port knows no https without a certificate
        Files.writeString(file, own.replace("link: ''", "link: play.example.com:8110"));
        Assertions.assertEquals("http://play.example.com:8110", loader.load().web().link());
        Files.writeString(file, own.replace("link: ''", "link: play.example.com:8443"));
        Assertions.assertEquals("https://play.example.com:8443", loader.load().web().link());
        // As in a file from before there was a link
        Files.writeString(file, own.replace("link: ''", ""));
        Assertions.assertEquals("", loader.load().web().link());
    }

    @Test
    void websitesMayAskOnlyWhenTheOwnerSaysSo() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        Assertions.assertFalse(loader.load().web().webApi());
        Path file = this.folder.resolve("settings/web.yml");
        String own = Files.readString(file);
        Files.writeString(file, own.replace("web-api: false", "web-api: true"));
        Assertions.assertTrue(loader.load().web().webApi());
        // As in a file from before there was one
        Files.writeString(file, own.replace("web-api: false", ""));
        Assertions.assertFalse(loader.load().web().webApi());
    }

    @Test
    void coordinatesAreCopiedAsTheOwnerWantsButNeverWithoutBoth() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        Assertions.assertEquals("{x} ~ {z}", loader.load().page().copyCoordinatesAs());
        Path file = this.folder.resolve("settings/page.yml");
        String line = "copy-coordinates-as: '{x} ~ {z}'", own = Files.readString(file);
        Files.writeString(file, own.replace(line, "copy-coordinates-as: '{x} {z}'"));
        Assertions.assertEquals("{x} {z}", loader.load().page().copyCoordinatesAs());
        Files.writeString(file, own.replace(line, "copy-coordinates-as: '{x} ~ {y}'"));
        Assertions.assertEquals("{x} ~ {z}", loader.load().page().copyCoordinatesAs());
        // As in a file from before there was a choice
        Files.writeString(file, own.replace(line, ""));
        Assertions.assertEquals("{x} ~ {z}", loader.load().page().copyCoordinatesAs());
    }

    @Test
    void theOwnersFileIsNeverChanged() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Path file = this.folder.resolve("settings/worlds.yml");
        String own = Files.readString(file).replace("radius: 3000", "radius: 500 # mine");
        Files.writeString(file, own);
        Assertions.assertEquals(500, loader.load().worlds().getFirst().radius());
        Assertions.assertEquals(own, Files.readString(file));
    }

    @Test
    void onlyKnownGlobesCount() {
        Assertions.assertEquals("whole", new WorldSettings("world", null, 0, 0, 2000, 1000, " Whole", null).globe());
        Assertions.assertNull(new WorldSettings("world", null, 0, 0, 2000, -5, "false", null).globe());
        Assertions.assertEquals(0, new WorldSettings("world", null, 0, 0, 2000, -5, null, null).radiusZ());
    }

    @Test
    void aWorldOpensWhereTheSettingsSay() {
        WorldSettings world = new WorldSettings("world", null, 100, -50, 2000, 0, null, null);
        Assertions.assertArrayEquals(new int[] {100, -50, 4000, 0}, world.start().numbers(world), "all of it from above");
        Assertions.assertArrayEquals(new int[] {0, 7, 600, 72}, new StartSettings(0, 7, 600, "3D").numbers(world));
        Assertions.assertArrayEquals(new int[] {100, -50, 4000, 0}, new StartSettings(null, null, -1, "odd").numbers(world));
        StartSettings flying = new StartSettings(0, 7, 600, "Free-flight");
        Assertions.assertArrayEquals(new int[] {0, 7, 600, 72}, flying.numbers(world), "from where 3D would be");
        Assertions.assertTrue(flying.isFlying());
        Assertions.assertFalse(new StartSettings(0, 7, 600, "3D").isFlying());
    }

    @Test
    void whatWasChosenByCommandStaysAndTheFileCountsMore() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        Choices choices = new Choices(new PluginFolder(this.folder));
        Assertions.assertFalse(loader.load().with(choices).server().acceptMojangDownload());
        choices.acceptDownload();
        choices.chooseLink("play.example.com:8110");
        PrettyMapSettings now = loader.load().with(new Choices(new PluginFolder(this.folder)));
        Assertions.assertTrue(now.server().acceptMojangDownload());
        Assertions.assertEquals("http://play.example.com:8110", now.web().link());
        Path file = this.folder.resolve("settings/web.yml");
        Files.writeString(file, Files.readString(file).replace("link: ''", "link: map.example.com"));
        Path page = this.folder.resolve("settings/page.yml");
        Files.writeString(page, Files.readString(page).replace("only-flat: false", "only-flat: true"));
        Assertions.assertEquals("https://map.example.com", loader.load().with(choices).web().link());
        Assertions.assertTrue(loader.load().with(choices).page().onlyFlat(), "whatever has no choice stays as written");
        Assertions.assertEquals("day", loader.load().with(choices).page().timeOfDay());
        Files.writeString(page, Files.readString(page).replace("time-of-day: day", "time-of-day: World"));
        Assertions.assertEquals("world", loader.load().with(choices).page().timeOfDay());
        Files.writeString(page, Files.readString(page).replace("time-of-day: World", "time-of-day: noon"));
        Assertions.assertEquals("day", loader.load().with(choices).page().timeOfDay());
    }

    @Test
    void whatTheOwnerChangedIsKnownUntilTheMapFollowsIt() throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.loadToFollow();
        Assertions.assertEquals(List.of(), loader.changedFiles(), "the files that it wrote itself are no news");
        Path web = this.folder.resolve("settings/web.yml");
        String before = Files.readString(web);
        Files.writeString(web, before.replace("link: ''", "link: https://map.example.com"));
        Assertions.assertEquals(List.of("web.yml"), loader.changedFiles());
        // As for a choice by command, after which the map does not follow everything
        loader.load();
        Assertions.assertEquals(List.of("web.yml"), loader.changedFiles());
        Files.writeString(web, before);
        Assertions.assertEquals(List.of(), loader.changedFiles(), "saved again, but as it was");

        Files.writeString(web, before.replace("link: ''", "link: https://map.example.com"));
        Path page = this.folder.resolve("settings/page.yml");
        String usual = Files.readString(page);
        Files.writeString(page, "hide: [clock\n");
        Assertions.assertThrows(IOException.class, loader::loadToFollow);
        Assertions.assertEquals(List.of("page.yml", "web.yml"), loader.changedFiles(), "a mistake in one file keeps all the old settings");
        Files.writeString(page, usual);
        Assertions.assertEquals("https://map.example.com", loader.loadToFollow().web().link());
        Assertions.assertEquals(List.of(), loader.changedFiles());

        Path style = this.folder.resolve("settings/style.css");
        Files.writeString(style, "a {}");
        Assertions.assertEquals(List.of("style.css"), loader.changedFiles());
        loader.loadToFollow();
        Files.delete(style);
        Assertions.assertEquals(List.of("style.css"), loader.changedFiles());
    }

    private @NotNull PrettyMapSettings with(@NotNull String file, @NotNull String more) throws IOException {
        SettingsLoader loader = new SettingsLoader(new PluginFolder(this.folder), Logger.getLogger("test"));
        loader.load();
        Files.writeString(this.folder.resolve("settings/" + file + ".yml"), more);
        return loader.load();
    }

    @Test
    void withNothingSetTheMapIsDrawnAndServedAsUsual() throws IOException {
        for (PrettyMapSettings usual : List.of(with("server", "{}"), with("web", "{}"))) {
            Assertions.assertEquals(DrawingRules.USUAL, usual.server().drawing());
            Assertions.assertEquals(45, usual.server().pauseAboveMspt());
            Assertions.assertEquals(List.of(), usual.server().hideBlocks());
            Assertions.assertEquals("", usual.server().mapFolder());
            Assertions.assertNull(usual.server().gameMenu(), "it has the title of the page");
            WebRules rules = usual.web().rules();
            Assertions.assertEquals(new WebRules(true, "", 2000, 100, Set.of(), rules.proxies()), rules);
        }
    }

    @Test
    void wrongNumbersForDrawingBreakNothing() throws IOException {
        ServerSettings low = with("server", "core-percent: 3\npause-above-mspt: 1\ncore-percent-while-busy: 90\nredraw-same-place-every: 0.01\n"
                + "wait-while-nobody-looks: -5\nnight: false").server();
        Assertions.assertEquals(new DrawingRules(3, 3, 400, 0, false, ALL), low.drawing());
        Assertions.assertEquals(10, low.pauseAboveMspt());
        ServerSettings high = with("server", "core-percent: 200\npause-above-mspt: 90\ncore-percent-while-busy: 90\nredraw-same-place-every: 2.5\n"
                + "wait-while-nobody-looks: 600").server();
        Assertions.assertEquals(new DrawingRules(200, 90, 2500, 600_000, true, ALL), high.drawing());
        Assertions.assertEquals(50, high.pauseAboveMspt());
        Assertions.assertTrue(high.accepted().acceptMojangDownload());
        Assertions.assertEquals(high, withoutConsent(high.accepted()), "nothing else is another one");
    }

    @Test
    void drawingMayUseAsManyCoresAsTheOwnerSays() throws IOException {
        Assertions.assertEquals(1000, with("server", "core-percent: 1000").server().corePercent());
        Assertions.assertEquals(6400, with("server", "core-percent: 6400").server().corePercent());
    }

    private static @NotNull ServerSettings withoutConsent(@NotNull ServerSettings all) {
        return new ServerSettings(false, all.corePercent(), all.corePercentWhileBusy(), all.pauseAboveMspt(), all.redrawSamePlaceEvery(),
                all.waitWhileNobodyLooks(), all.night(), all.playerHeads(), all.bannerPatterns(), all.signText(), all.paintings(), all.itemFrames(), all.mapsInFrames(), all.displays(), all.displayText(), all.headsFrom(), all.skinsFrom(), all.hideBlocks(), all.resourcePacks(), all.mapFolder(), all.gameMenu(), all.aliases());
    }

    @Test
    void blocksShowOnlyWhatTheOwnerWants() throws IOException {
        Map<String, BlockDetail.Kind> names = Map.of("player-heads", BlockDetail.Kind.HEAD, "banner-patterns", BlockDetail.Kind.BANNER, "sign-text", BlockDetail.Kind.SIGN, "paintings", BlockDetail.Kind.PAINTING,
                "maps-in-frames", BlockDetail.Kind.MAP, "displays", BlockDetail.Kind.DISPLAY, "display-text", BlockDetail.Kind.TEXT);
        for (Map.Entry<String, BlockDetail.Kind> name : names.entrySet()) {
            Set<BlockDetail.Kind> others = ALL.stream().filter(kind -> kind != name.getValue()).collect(Collectors.toSet());
            Assertions.assertEquals(others, with("server", name.getKey() + ": false").server().drawing().details());
        }
        Assertions.assertEquals(EnumSet.allOf(BlockDetail.Kind.class), ALL, "all of them show until the owner says otherwise");
    }

    @Test
    void mapsShowOnlyInFrames() throws IOException {
        Set<BlockDetail.Kind> without = EnumSet.complementOf(EnumSet.of(BlockDetail.Kind.FRAME, BlockDetail.Kind.MAP));
        Assertions.assertEquals(without, with("server", "item-frames: false").server().drawing().details());
        Assertions.assertEquals(without, with("server", "maps-in-frames: true\nitem-frames: false").server().drawing().details());
    }

    @Test
    void namesAreTakenAsPeopleWriteThem() throws IOException {
        ServerSettings settings = with("server", "hide-blocks: [' Cobweb', 'minecraft:cobweb', 'nexo:thing', '']\nresource-packs: ['', ' a.zip ']\n"
                + "map-folder: ' /mnt/map '\ngame-menu: ''").server();
        Assertions.assertEquals(List.of("minecraft:cobweb", "nexo:thing"), settings.hideBlocks());
        Assertions.assertEquals(List.of("a.zip"), settings.resourcePacks());
        Assertions.assertEquals("/mnt/map", settings.mapFolder());
        Assertions.assertEquals("", settings.gameMenu());
    }

    @Test
    void visitorsMayDoWhatTheOwnerWants() throws IOException {
        WebRules rules = with("web", "search-engines: false\nembed-on: [forum.example.com, '']\nlive-pages-per-world: 5\napi-questions: 3\n"
                + "api-hide: [Players, heights]\ntrusted-proxies: [203.0.113.0/24]").web().withLink("a.example").rules();
        Assertions.assertEquals(new WebRules(false, "frame-ancestors 'self' forum.example.com", 5, 10, Set.of("players", "heights"), rules.proxies()), rules);
        Assertions.assertEquals(10_000, with("web", "api-questions: 99999999").web().rules().questions());
    }

    @Test
    void aPauseStaysOverARestart() throws IOException {
        PluginFolder folder = new PluginFolder(this.folder);
        Assertions.assertFalse(new Choices(folder).isPaused());
        new Choices(folder).pause(true);
        Assertions.assertTrue(new Choices(folder).isPaused());
        new Choices(folder).pause(false);
        Assertions.assertFalse(new Choices(folder).isPaused());
    }

    @Test
    void theMapMayLieElsewhere() {
        PluginFolder folder = new PluginFolder(this.folder);
        Assertions.assertEquals(this.folder.resolve("generated/map"), folder.map(""));
        Assertions.assertEquals(Path.of("maps/city"), folder.map("maps/city"));
    }
}
