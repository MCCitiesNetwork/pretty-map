package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.ShownLayer;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class PlotMarkersTest {

    private static final Where WORLD = new Where(Key.key("plots"), "plots");
    private static final Map<UUID, String> NAMES = Map.of(Plots.STEVE, "Steve", Plots.ALEX, "Alex", new UUID(4, 4), "Mallory");
    private static final PlotFacts OAK = Plots.full(1, 1, Plots.STEVE, "Oak House", false, true);
    private static final PlotFacts SECRET = Plots.full(5, 5, Plots.STEVE, "Lair", true, true);
    private static final PlotFacts TOWN_HALL = Plots.of(Plots.plot(3, 1), null, "");
    private static final PlotFacts PLAIN = Plots.of(Plots.plot(3, 4), Plots.ALEX, "");

    /** The settings that come with the module, with these lines in place of theirs. */
    private static PlotSettings settings(List<String> problems, String... lines) throws ConfigurateException {
        ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(PlotMarkersTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8))).build().load();
        ConfigurationNode own = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return PlotSettings.read(own.mergeFrom(bundled), problems::add);
    }

    private static PlotMarkers markers(String... lines) throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        PlotMarkers markers = new PlotMarkers(settings(problems, lines), new Names(NAMES::get, id -> null), Messages.english(), ZoneOffset.UTC,
                (world, x, z) -> 80);
        Assertions.assertEquals(List.of(), problems);
        return markers;
    }

    private static Map<PlotLayer, Map<String, Marker>> all(PlotMarkers markers, AreaFacts... areas) {
        return all(markers, null, areas);
    }

    private static Map<PlotLayer, Map<String, Marker>> all(PlotMarkers markers, Rectangle map, AreaFacts... areas) {
        Map<PlotLayer, ShownLayer> layers = Arrays.stream(PlotLayer.values()).collect(Collectors.toMap(layer -> layer, layer -> new ShownLayer()));
        show(markers, new MarkerGroups<>(), layers, map, areas);
        return shown(layers);
    }

    private static void show(PlotMarkers markers, MarkerGroups<Object> on, Map<PlotLayer, ShownLayer> layers, Rectangle map, AreaFacts... areas) {
        markers.show(on, new HashMap<>(layers), List.of(new PlotMarkers.InWorld(WORLD, List.of(areas), map)), (world, x, z) -> true);
    }

    private static Map<PlotLayer, Map<String, Marker>> shown(Map<PlotLayer, ShownLayer> layers) {
        return layers.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, layer -> Map.copyOf(layer.getValue().in(WORLD.world()))));
    }

    private static Map<String, Marker> forSale(String... lines) throws ConfigurateException {
        return all(markers(lines), Plots.area(OAK, SECRET, TOWN_HALL, PLAIN)).get(PlotLayer.FOR_SALE);
    }

    private static Map<String, Marker> show(List<PlotFacts> plots, String... lines) throws ConfigurateException {
        return all(markers(lines), Plots.area(plots.toArray(PlotFacts[]::new))).get(PlotLayer.PLOTS);
    }

    private static Map<String, Marker> show(String... lines) throws ConfigurateException {
        return show(List.of(OAK, SECRET, TOWN_HALL, PLAIN), lines);
    }

    /** The ids of all land that is shown. */
    private static Set<String> land(String... lines) throws ConfigurateException {
        return show(lines).keySet().stream().filter(id -> !id.startsWith("name:")).collect(Collectors.toSet());
    }

    private static String text(Map<String, Marker> markers) {
        return markers.values().stream().map(marker -> marker.label() + "\n" + marker.detail()).collect(Collectors.joining("\n"));
    }

    @Test
    void aPlotHasItsLandItsNameAndItsCard() throws ConfigurateException {
        Map<String, Marker> all = show();
        Marker land = all.get("1;1");
        Assertions.assertEquals("Oak House", land.label());
        Assertions.assertEquals("""
                **Plot:** 1;1
                **Owner:** Steve
                **For sale:** $1,234.50
                **Size:** 42 x 42 blocks
                **Rating:** 7.5 of 10
                **Finished:** 2026-01-02
                **Claimed:** 2026-01-01
                **About:** A \\*fine\\* house
                **Go there:** /plot visit plots;1;1""", land.detail());
        Assertions.assertInstanceOf(Shape.Ground.class, land.shape());
        Marker name = all.get("name:1;1");
        Assertions.assertEquals(List.of(land.label(), land.detail(), "none", 600.0), List.of(name.label(), name.detail(), name.icon(), name.farthest()));
        Assertions.assertEquals(new Shape.Point(25, 80, 25), name.shape());
        Assertions.assertEquals("Plot 3;4", all.get("3;4").label());
        Assertions.assertFalse(all.get("3;4").detail().contains("Plot:"), "the title says it");
    }

    @Test
    void plotsShowFromAnyDistanceUnlessSomebodyWantsOtherwise() throws ConfigurateException {
        double anywhere = Marker.ground(Plots.GRID.first().corners()).build().farthest();
        Assertions.assertEquals(anywhere, show().get("1;1").farthest());
        Assertions.assertEquals(anywhere, show("farthest: 100").get("1;1").farthest());
        Assertions.assertEquals(100, show("farthest: 100", "hide-from-afar: true").get("1;1").farthest());
    }

    @Test
    void mergedPlotsAreOneWithOneCard() throws ConfigurateException {
        List<PlotFacts> plots = new ArrayList<>(Plots.merged(Plots.GRID, "1;1", "1;2", "2;2"));
        plots.set(2, Plots.of(plots.get(2), Plots.ALEX, ""));
        Map<String, Marker> all = show(plots);
        Assertions.assertEquals(Set.of("1;1", "name:1;1"), all.keySet());
        String card = all.get("1;1").detail();
        Assertions.assertTrue(card.contains("**Owner:** Alex, Steve\n**Size:** up to 91 x 91 blocks\n**Merged:** 3 plots"), card);
    }

    @Test
    void trustedAndDeniedShowOnlyWhenTheOwnerOfTheServerWantsIt() throws ConfigurateException {
        String usual = text(show());
        for (String name : List.of("Alex, somebody unknown", "everybody", "Mallory", "Trusted", "Members", "Denied")) {
            Assertions.assertFalse(usual.contains(name), name);
        }
        String trusted = text(show("trusted: true"));
        Assertions.assertTrue(trusted.contains("**Trusted:** Alex, somebody unknown\n**Members:** everybody"), trusted);
        Assertions.assertFalse(trusted.contains("Mallory"));
        Assertions.assertTrue(text(show("denied: true")).contains("**Denied:** Mallory"));
    }

    @Test
    void withoutOwnersNothingTellsWhoseAPlotIs() throws ConfigurateException {
        String[] without = {"owners: false", "colours:", "  of-owners:", "    Steve: \"#112233\"", "  server-plots: none"};
        Map<String, Marker> all = show(without);
        Assertions.assertFalse(text(all).contains("Steve") || text(all).contains("Owner"), text(all));
        Assertions.assertEquals(Set.of(0x339AF0), all.values().stream().map(Marker::colour).collect(Collectors.toSet()));
    }

    @Test
    void whatTheGameHidesThatTheMapHidesToo() throws ConfigurateException {
        Map<String, Marker> all = show("trusted: true", "denied: true", "colours:", "  of-owners:", "    Steve: \"#112233\"", "  done: \"#445566\"");
        Marker secret = all.get("5;5");
        Assertions.assertEquals("Plot 5;5", secret.label());
        Assertions.assertEquals("**Size:** 42 x 42 blocks", secret.detail());
        Assertions.assertEquals(0x339AF0, secret.colour());
        Assertions.assertEquals(secret.detail(), all.get("name:5;5").detail());
    }

    @Test
    void oneSecretPlotMakesAllThatAreMergedWithItSecret() throws ConfigurateException {
        PlotFacts left = Plots.plot(Plots.GRID, 1, 1, PlotFacts.EAST);
        PlotFacts right = new PlotFacts(2, 1, Plots.GRID.of(2, 1), PlotFacts.WEST, Plots.STEVE, "", 1, List.of(), List.of(), List.of(), 0, 0, "", "",
                true, true, null);
        Assertions.assertFalse(text(show(List.of(left, right))).contains("Steve"));
    }

    @Test
    void nobodyIsSentWhereStrangersMayNotGo() throws ConfigurateException {
        Assertions.assertFalse(text(show(List.of(Plots.full(1, 1, Plots.STEVE, "", false, false)))).contains("/plot visit"));
    }

    @Test
    void plotsOfTheServerSaySo() throws ConfigurateException {
        Marker hall = show().get("3;1");
        Assertions.assertTrue(hall.detail().contains("**Owner:** the server"));
        Assertions.assertEquals(0x868E96, hall.colour());
        Assertions.assertFalse(text(show(List.of(TOWN_HALL), "owners: false")).contains("the server"));
    }

    @Test
    void coloursFollowTheirOrder() throws ConfigurateException {
        Assertions.assertEquals(OwnColour.of(Plots.STEVE), show().get("1;1").colour(), "also while it is for sale");
        Assertions.assertEquals(OwnColour.of(Plots.ALEX), show().get("3;4").colour(), "its owner's own");
        Assertions.assertEquals(0x339AF0, show("colours:", "  one-for-each-owner: false").get("3;4").colour());
        Assertions.assertEquals(0x111111, show("colours:", "  done: \"#111111\"").get("1;1").colour());
        Assertions.assertEquals(0x222222, show("colours:", "  of-owners:", "    steve: \"#222222\"").get("1;1").colour());
        Assertions.assertEquals(0x333333, show("colours:", "  of-worlds:", "    PLOTS: \"#333333\"").get("3;4").colour());
        for (String id : List.of("3;4", "plots;3;4", "minecraft:plots;3;4")) {
            Assertions.assertEquals(0x444444, show("colours:", "  of-owners:", "    Alex: \"#222222\"", "  of-plots:", "    \"" + id + "\": \"#444444\"")
                    .get("3;4").colour(), id);
        }
    }

    @Test
    void plotsForSaleAreInALayerOfTheirOwn() throws ConfigurateException {
        Map<String, Marker> sale = forSale();
        Assertions.assertEquals(Set.of("1;1", "name:1;1"), sale.keySet(), "and nothing of the plot that hides its price");
        Assertions.assertEquals(0xFFD43B, sale.get("1;1").colour());
        for (String id : sale.keySet()) {
            // Only then does the search list it once
            Marker same = show().get(id);
            Assertions.assertEquals(List.of(same.label(), same.detail(), same.shape()), List.of(sale.get(id).label(), sale.get(id).detail(), sale.get(id).shape()));
        }
        Assertions.assertEquals(0x111111, forSale("colours:", "  for-sale: \"#111111\"", "  of-plots:", "    \"1;1\": \"#222222\"").get("1;1").colour());
        Assertions.assertEquals(Map.of(), forSale("hide: [Steve]"));
    }

    @Test
    void aPlotThatIsSoldLeavesItsLayer() throws ConfigurateException {
        PlotMarkers markers = markers();
        Assertions.assertEquals(2, all(markers, Plots.area(OAK)).get(PlotLayer.FOR_SALE).size());
        Assertions.assertEquals(Map.of(), all(markers, Plots.area(Plots.plot(1, 1))).get(PlotLayer.FOR_SALE));
    }

    @Test
    void onlyAndHideMeanOwnersWorldsAndPlots() throws ConfigurateException {
        Assertions.assertEquals(Set.of("1;1", "5;5", "3;1", "3;4"), land());
        Assertions.assertEquals(Set.of("1;1", "5;5"), land("only: [Steve]"));
        Assertions.assertEquals(Set.of("3;4"), land("only: [plots/alex]"));
        Assertions.assertEquals(Set.of("1;1", "5;5", "3;4"), land("hide: [server]"));
        Assertions.assertEquals(Set.of("3;1", "3;4"), land("hide: ['plot:oak house', 'plot:plots;5;5']"));
        Assertions.assertEquals(Set.of("1;1", "5;5", "3;1"), land("hide: ['plot:3;4']"));
        Assertions.assertEquals(Set.of(), land("hide: ['world:plots']"));
    }

    @Test
    void areasOfTheSameWorldKeepTheirPlotsApart() throws ConfigurateException {
        AreaFacts north = new AreaFacts("plots", "north", List.of(OAK), Plots.GRID, Plots.ENDLESS, 0);
        AreaFacts south = new AreaFacts("plots", "south", List.of(OAK), Plots.GRID, Plots.ENDLESS, 0);
        Map<String, Marker> all = all(markers(), north, south).get(PlotLayer.PLOTS);
        Assertions.assertEquals(Set.of("north;1;1", "name:north;1;1", "south;1;1", "name:south;1;1"), all.keySet());
        Assertions.assertTrue(all.get("south;1;1").detail().endsWith("/plot visit plots;south;1;1"));
    }

    @Test
    void freePlotsSayWhatTheyCost() throws ConfigurateException {
        AreaFacts area = new AreaFacts("plots", "", List.of(OAK), Plots.GRID, Plots.ENDLESS, 100);
        Map<String, Marker> free = all(markers("most-free-plots: 3"), new Rectangle(-500, -500, 500, 500), area).get(PlotLayer.FREE);
        Assertions.assertEquals(3, free.size());
        Marker middle = free.get("0;0");
        Assertions.assertEquals("Free plot 0;0", middle.label());
        Assertions.assertEquals("**Size:** 42 x 42 blocks\n**Price:** $100\n**Make it yours:** stand on it and type /plot claim", middle.detail());
        Assertions.assertEquals(0xF1F3F5, middle.colour());
    }

    @Test
    void namesCanBeLeftOut() throws ConfigurateException {
        Assertions.assertEquals(Set.of("1;1", "5;5", "3;1", "3;4"), show("farthest-names: 0").keySet());
    }

    @Test
    void textsCanSayAnythingThatIsKnown() throws ConfigurateException {
        Marker land = show("texts:", "  plot-with-alias: \"{alias} ({cluster})\"", "  details: [\"{width}/{height}/{area}/{world}\", \"{part}\", \"{unknown}\"]").get("1;1");
        Assertions.assertEquals("Oak House (Old Town)", land.label());
        Assertions.assertEquals("42/42/1,764/plots", land.detail());
    }

    @Test
    void anEmptyFileMeansTheSettingsThatComeWithTheModule() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        Assertions.assertEquals(settings(problems), PlotSettings.read(BasicConfigurationNode.root(), problems::add));
        Assertions.assertEquals(List.of(), problems);
    }

    @Test
    void mistakesAreToldAndTheUsualValueCounts() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        PlotSettings settings = settings(problems, "colours:", "  plots: red", "  done: green", "currency: euro", "read-again-after: 0");
        Assertions.assertEquals(3, problems.size(), problems.toString());
        Assertions.assertEquals(0x339AF0, settings.colours().plots());
        Assertions.assertNull(settings.colours().done());
        Assertions.assertEquals(1, settings.secondsBetweenAll());
    }

    @Test
    void aNewNameCountsAtOnceAndFilesAreReadOnce() {
        List<UUID> asked = new ArrayList<>();
        Map<UUID, String> memory = new HashMap<>();
        Names names = new Names(memory::get, id -> {
            asked.add(id);
            return id.equals(Plots.STEVE) ? "Old" : null;
        });
        Assertions.assertEquals(List.of("Old", "Old", "", ""), List.of(names.of(Plots.STEVE), names.of(Plots.STEVE), names.of(Plots.GHOST), names.of(Plots.GHOST)));
        Assertions.assertEquals(List.of(Plots.STEVE, Plots.GHOST), asked);
        Assertions.assertFalse(names.refresh());
        memory.put(Plots.STEVE, "New");
        Assertions.assertTrue(names.refresh());
        memory.clear();
        Assertions.assertFalse(names.refresh());
        Assertions.assertEquals("New", names.of(Plots.STEVE));
    }

    @Test
    void whatChangesShowsAndTheRestIsTheSameAsBefore() throws ConfigurateException {
        Map<UUID, String> memory = new HashMap<>(NAMES);
        double[] height = {80};
        PlotMarkers markers = new PlotMarkers(settings(new ArrayList<>()), new Names(memory::get, id -> null), Messages.english(), ZoneOffset.UTC,
                (world, x, z) -> height[0]);
        MarkerGroups<Object> on = new MarkerGroups<>();
        Map<PlotLayer, ShownLayer> layers = Arrays.stream(PlotLayer.values()).collect(Collectors.toMap(layer -> layer, layer -> new ShownLayer()));
        Rectangle map = new Rectangle(0, 0, 500, 500);
        show(markers, on, layers, map, Plots.area(OAK, PLAIN));
        Map<String, Marker> before = shown(layers).get(PlotLayer.PLOTS);
        layers.values().forEach(ShownLayer::takeChanges);
        show(markers, on, layers, map, Plots.area(OAK, PLAIN));
        Assertions.assertEquals(0, layers.values().stream().mapToInt(ShownLayer::takeChanges).sum());
        show(markers, on, layers, map, Plots.area(Plots.of(OAK, Plots.STEVE, "Elm"), PLAIN, TOWN_HALL));
        Map<String, Marker> after = shown(layers).get(PlotLayer.PLOTS);
        Assertions.assertSame(before.get("3;4"), after.get("3;4"), "nobody makes it again");
        Assertions.assertEquals("Elm", after.get("1;1").label());
        Assertions.assertTrue(after.containsKey("3;1"));
        Assertions.assertFalse(shown(layers).get(PlotLayer.FREE).containsKey("3;1"));
        height[0] = 90;
        show(markers, on, layers, map, Plots.area(PLAIN));
        Assertions.assertEquals(new Shape.Point(123, 90, 172), shown(layers).get(PlotLayer.PLOTS).get("name:3;4").shape());
        Assertions.assertTrue(shown(layers).get(PlotLayer.FREE).containsKey("3;1"));
        memory.put(Plots.ALEX, "Alexandra");
        show(markers, on, layers, map, Plots.area(PLAIN));
        Map<String, Marker> renamed = shown(layers).get(PlotLayer.PLOTS);
        Assertions.assertEquals(Set.of("3;4", "name:3;4"), renamed.keySet());
        Assertions.assertTrue(renamed.get("3;4").detail().contains("**Owner:** Alexandra"));
    }

    @Test
    void mergedPlotsAreMadeAnewWhenAnyOfThemChangesAndFreeOnesWithAnotherPrice() throws ConfigurateException {
        PlotMarkers markers = markers();
        MarkerGroups<Object> on = new MarkerGroups<>();
        Map<PlotLayer, ShownLayer> layers = Arrays.stream(PlotLayer.values()).collect(Collectors.toMap(layer -> layer, layer -> new ShownLayer()));
        Rectangle map = new Rectangle(0, 0, 500, 500);
        List<PlotFacts> plots = new ArrayList<>(Plots.merged(Plots.GRID, "1;1", "1;2"));
        show(markers, on, layers, map, new AreaFacts("plots", "", List.copyOf(plots), Plots.GRID, Plots.ENDLESS, 100));
        Assertions.assertTrue(shown(layers).get(PlotLayer.PLOTS).get("1;1").detail().contains("**Owner:** Steve\n"));
        plots.set(1, Plots.of(plots.get(1), Plots.ALEX, ""));
        show(markers, on, layers, map, new AreaFacts("plots", "", List.copyOf(plots), Plots.GRID, Plots.ENDLESS, 200));
        Assertions.assertTrue(shown(layers).get(PlotLayer.PLOTS).get("1;1").detail().contains("**Owner:** Alex, Steve\n"));
        for (Marker free : shown(layers).get(PlotLayer.FREE).values()) {
            Assertions.assertTrue(free.detail().contains("**Price:** $200\n"), free.detail());
        }
    }

    @Test
    void commandsWithoutEventsAreHeard() {
        for (String command : List.of("/plot alias set Oak", "p2 alias remove", "/PlotSquared:plots cluster create", "plot confirm")) {
            Assertions.assertTrue(PlotNews.isSilent(command), command);
        }
        for (String command : List.of("/plot claim", "/plot visit 1;1", "/msg Steve alias", "/plots", "/warp plot alias")) {
            Assertions.assertFalse(PlotNews.isSilent(command), command);
        }
    }
}
