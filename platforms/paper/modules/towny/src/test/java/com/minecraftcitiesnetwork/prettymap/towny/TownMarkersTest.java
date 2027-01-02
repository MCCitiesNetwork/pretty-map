package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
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
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class TownMarkersTest {

    private static final int SIZE = 16;
    private static final Where WORLD = new Where(Key.key("overworld"), "world");
    private static final Where NETHER = new Where(Key.key("the_nether"), "world_nether");
    private static final UUID OAKFORD = new UUID(1, 1);
    private static final UUID PINE_HILL = new UUID(2, 2);
    private static final UUID LONELY = new UUID(3, 3);
    private static final UUID ISLES = new UUID(4, 4);
    private static final UUID EMPIRE = new UUID(5, 5);
    private static final long NEW_YEAR = 1_767_225_600_000L;
    private static final TownFacts.Rules RULES = new TownFacts.Rules(true, false, true, false);

    private static Facts facts(UUID id, String name, Integer colour, String leader, boolean isPublic, List<UUID> allies, List<UUID> enemies) {
        return new Facts(id, name, colour, leader, 12, NEW_YEAR, true, isPublic, false, true, new Facts.Spot("world", 5, 70, 6),
                "Come *all*", new Facts.Money(1234.5, 5, true, 20.0), List.of("Zoe", "adam"),
                Map.of("assistant", List.of("adam"), "helper", List.of()), allies, enemies);
    }

    private static TownFacts town(Facts facts, UUID nation, boolean isCapital, Long ruined, Map<String, TownFacts.Land> land) {
        return new TownFacts(facts, nation, isCapital, ruined, "Fred", null, RULES, land);
    }

    private static TownFacts.Land land(int x, int z, int wide, int high, TownFacts.Plot... plots) {
        return new TownFacts.Land(blocks(x, z, wide, high), List.of(plots), Set.of());
    }

    private static Blocks blocks(int x, int z, int wide, int high) {
        return Blocks.of(LongStream.range(0, (long) wide * high).map(i -> Blocks.at(x + (int) (i % wide), z + (int) (i / wide))).toArray());
    }

    private static TownFacts.Plot plot(int x, int z, String kind, String name, Double price, UUID group) {
        return new TownFacts.Plot(Blocks.at(x, z), kind, name, price, group, "Olga");
    }

    private static final TownFacts CAPITAL = town(facts(OAKFORD, "Oakford", 0x112233, "Steve", true, List.of(), List.of()), ISLES, true, null,
            Map.of("world", new TownFacts.Land(Blocks.together(List.of(blocks(0, 0, 3, 3), blocks(40, 40, 2, 1), blocks(80, 0, 1, 1))),
                    List.of(), Set.of(Blocks.at(1, 1), Blocks.at(41, 40))), "world_nether", land(0, 0, 1, 1)));
    private static final TownFacts HIDDEN_SPAWN = town(facts(PINE_HILL, "Pine_Hill", null, "Alex", false, List.of(), List.of()), ISLES, false, null,
            Map.of("world", land(3, 0, 2, 2)));
    private static final TownFacts RUINED = town(facts(LONELY, "Lonely", 0x445566, null, false, List.of(), List.of()), null, false, NEW_YEAR,
            Map.of("world", land(-9, -9, 1, 1)));
    private static final TownFacts ENEMY = town(facts(new UUID(6, 6), "Rome", 0x777777, "Caesar", true, List.of(), List.of()), EMPIRE, true, null,
            Map.of("world", land(-20, 0, 2, 2)));
    private static final List<NationFacts> NATIONS = List.of(
            new NationFacts(facts(ISLES, "Northern_Isles", 0xAABBCC, "Steve", true, List.of(), List.of(EMPIRE)), OAKFORD),
            new NationFacts(facts(EMPIRE, "Empire", 0x010101, "Caesar", true, List.of(), List.of()), new UUID(6, 6)));

    /** The settings that come with the module, with these lines in place of theirs. */
    static TownSettings settings(List<String> problems, String... lines) throws ConfigurateException {
        ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(TownMarkersTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8))).build().load();
        ConfigurationNode own = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return TownSettings.read(own.mergeFrom(bundled), problems::add);
    }

    private static Map<String, Map<TownLayer, Map<String, Marker>>> show(List<TownFacts> towns, String... lines) throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        TownMarkers markers = new TownMarkers(settings(problems, lines), Map.of("town", "own:town", "capital", "own:capital", "ruined",
                "own:ruined", "outpost", "own:outpost"), ZoneOffset.UTC, Messages.english(), (world, x, z) -> 80);
        Assertions.assertEquals(List.of(), problems);
        Map<TownLayer, ShownLayer> layers = layers();
        show(markers, new MarkerGroups<>(), layers, towns, NATIONS);
        return shown(layers);
    }

    private static Map<TownLayer, ShownLayer> layers() {
        return Arrays.stream(TownLayer.values()).collect(Collectors.toMap(layer -> layer, layer -> new ShownLayer()));
    }

    private static void show(TownMarkers markers, MarkerGroups<Object> on, Map<TownLayer, ShownLayer> layers, List<TownFacts> towns, List<NationFacts> nations) {
        markers.show(on, new HashMap<>(layers), List.of(WORLD, NETHER), towns, nations, SIZE);
    }

    /** By the name of the world. */
    private static Map<String, Map<TownLayer, Map<String, Marker>>> shown(Map<TownLayer, ShownLayer> layers) {
        return Stream.of(WORLD, NETHER).collect(Collectors.toMap(Where::name, world -> layers.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, layer -> Map.copyOf(layer.getValue().in(world.world()))))));
    }

    private static Map<String, Marker> layer(TownLayer layer, String... lines) throws ConfigurateException {
        return show(List.of(CAPITAL, HIDDEN_SPAWN, RUINED, ENEMY), lines).get("world").get(layer);
    }

    private static Set<String> labels(Map<String, Marker> markers) {
        return markers.values().stream().map(Marker::label).collect(Collectors.toSet());
    }

    private static Set<String> everything(String... lines) throws ConfigurateException {
        return show(List.of(CAPITAL, HIDDEN_SPAWN, RUINED, ENEMY), lines).values().stream().flatMap(world -> world.values().stream())
                .flatMap(layer -> layer.entrySet().stream()).map(Object::toString).collect(Collectors.toSet());
    }

    @Test
    void aTownHasItsLandItsIconAndItsCard() throws ConfigurateException {
        Map<String, Marker> towns = layer(TownLayer.TOWNS);
        Marker land = towns.get(OAKFORD + "/0,0");
        Marker icon = towns.get(OAKFORD.toString());
        Assertions.assertInstanceOf(Shape.Ground.class, land.shape());
        Assertions.assertEquals(0x112233, land.colour());
        Assertions.assertEquals("own:capital", icon.icon());
        Assertions.assertEquals("Oakford", icon.label());
        Assertions.assertEquals("""
                **Nation:** Northern Isles
                **Mayor:** Steve
                **Residents:** 12
                **Size:** 13 plots
                **Founded:** 2026-01-01
                **Anybody can join:** yes
                **Open to visitors:** yes
                **Go there:** /t spawn Oakford""", icon.detail());
        Assertions.assertEquals(icon.detail(), land.detail(), "so that the search lists the town only once");
        Assertions.assertEquals(13, icon.importance());
    }

    @Test
    void nobodyLearnsOfMoneyOrResidentsUntilTheOwnerSaysSo() throws ConfigurateException {
        String details = "texts: {town-details: ['{bank}', '{tax}', '{upkeep}', '{names}', '{ranks}'], nation-details: ['{bank}', '{names}', '{ranks}'],"
                + " plot-details: ['{owner}']}";
        for (Marker marker : layer(TownLayer.TOWNS, details).values()) {
            Assertions.assertEquals("", marker.detail());
        }
        String town = layer(TownLayer.TOWNS, details, "money: true", "residents: true").get(OAKFORD.toString()).detail();
        Assertions.assertEquals("$1,234.50\n5%\n$20\nadam, Zoe\nassistant: adam", town);
        String all = String.join("\n", everything());
        for (String secret : List.of("Zoe", "adam", "1,234", "Fred", "Olga", "all")) {
            Assertions.assertFalse(all.contains(secret), secret);
        }
    }

    @Test
    void leadersCanBeLeftOut() throws ConfigurateException {
        String all = String.join("\n", everything("leaders: false", "texts: {town-details: ['{size}', '{mayor}', '{founder}'], nation-details: ['{leader}']}"));
        Assertions.assertTrue(all.contains("13 plots"));
        Assertions.assertFalse(all.contains("Steve") || all.contains("Fred"));
    }

    @Test
    void aSpawnShowsOnlyWhenItIsPublic() throws ConfigurateException {
        Map<String, Marker> towns = layer(TownLayer.TOWNS);
        Assertions.assertEquals(new Shape.Point(5, 71, 6), towns.get(OAKFORD.toString()).shape());
        Marker hidden = towns.get(PINE_HILL.toString());
        Assertions.assertEquals(new Shape.Point(56, 81, 8), hidden.shape(), "the middle of its land");
        Assertions.assertFalse(hidden.detail().contains("/t spawn"));
        Assertions.assertTrue(hidden.detail().contains("**Open to visitors:** no"));
    }

    @Test
    void theOtherWordsWorkAndWhatPlayersWroteIsPlain() throws ConfigurateException {
        Marker town = layer(TownLayer.TOWNS, "texts: {town-details: ['{board}', '{pvp} {fire} {mobs} {explosions} {peaceful}',"
                + " '{outposts} {area} {world}', '{founder}', 'Capital of {capital}']}").get(OAKFORD.toString());
        Assertions.assertEquals("Come \\*all\\*\non off on off no\n2 3,328 world\nFred\nCapital of Northern Isles", town.detail());
    }

    @Test
    void separateLandIsSeparateAndOutpostsHaveTheirIcon() throws ConfigurateException {
        Map<String, Marker> towns = layer(TownLayer.TOWNS);
        Assertions.assertTrue(towns.keySet().containsAll(Set.of(OAKFORD + "/0,0", OAKFORD + "/40,40", OAKFORD + "/80,0")));
        Marker outpost = towns.get(OAKFORD + "/40,40/outpost");
        Assertions.assertEquals("Outpost of Oakford", outpost.label());
        Assertions.assertEquals("own:outpost", outpost.icon());
        Assertions.assertEquals(2500, outpost.farthest());
        Assertions.assertFalse(towns.containsKey(OAKFORD + "/80,0/outpost"), "Towny does not call it one");
        Assertions.assertFalse(towns.containsKey(OAKFORD + "/0,0/outpost"), "that has the icon of the town");
        Assertions.assertEquals("own:ruined", towns.get(LONELY.toString()).icon());
        Assertions.assertTrue(towns.get(LONELY.toString()).detail().startsWith("**In ruins since:** 2026-01-01"));
        Assertions.assertEquals("own:town", towns.get(PINE_HILL.toString()).icon());
    }

    @Test
    void theMapByNationJoinsTheLandOfItsTowns() throws ConfigurateException {
        Map<String, Marker> nations = layer(TownLayer.NATIONS);
        Marker land = nations.get(ISLES + "/0,0");
        Assertions.assertEquals(0xAABBCC, land.colour());
        Assertions.assertEquals("Northern Isles", land.label());
        Assertions.assertEquals("**Leader:** Steve\n**Capital:** Oakford\n**Towns:** 2\n**Residents:** 24\n**Size:** 17 plots\n"
                + "**Founded:** 2026-01-01\n**Enemies:** Empire", land.detail());
        Assertions.assertFalse(nations.containsKey(OAKFORD + "/0,0"), "no town has land of its own there");
        Assertions.assertFalse(nations.containsKey(ISLES + "/3,0"), "land side by side is one piece");
        Assertions.assertEquals(0x868E96, nations.get(LONELY + "/-9,-9").colour(), "a town without a nation");
        Assertions.assertEquals(layer(TownLayer.TOWNS).get(OAKFORD.toString()), nations.get(OAKFORD.toString()), "the same icons in both");
    }

    @Test
    void namesOfNationsShowFromFarAwayAndBeforeAllOthers() throws ConfigurateException {
        Map<String, Marker> towns = layer(TownLayer.TOWNS);
        Marker nation = towns.get(ISLES.toString());
        Assertions.assertEquals("none", nation.icon());
        Assertions.assertEquals(towns.get(OAKFORD.toString()).shape(), nation.shape(), "where its capital is");
        Assertions.assertEquals(new Shape.Point(56, 81, 8), show(List.of(HIDDEN_SPAWN)).get("world").get(TownLayer.TOWNS).get(ISLES.toString()).shape(),
                "the middle of its land while its capital is nowhere on the map");
        Assertions.assertEquals(3000, nation.nearest());
        Assertions.assertTrue(nation.importance() > towns.values().stream().filter(marker -> !marker.icon().equals("none"))
                .mapToInt(Marker::importance).max().orElseThrow());
        Assertions.assertEquals(5000, towns.get(OAKFORD.toString()).farthest());
    }

    @Test
    void townsAndNationsWithoutAColourOfTownyKeepOneOfTheirOwn() throws ConfigurateException {
        int own = layer(TownLayer.TOWNS).get(PINE_HILL + "/3,0").colour();
        Assertions.assertEquals(OwnColour.of(PINE_HILL), own);
        Set<Integer> colours = IntStream.range(0, 200).mapToObj(i -> OwnColour.of(UUID.nameUUIDFromBytes(new byte[] {(byte) i})))
                .collect(Collectors.toSet());
        Assertions.assertTrue(colours.size() > 190, "hardly two are the same: " + colours.size());
    }

    @Test
    void whatIsHiddenIsNowhereNotEvenOnTheCardsOfOthers() throws ConfigurateException {
        Assertions.assertFalse(String.join("\n", everything("hide: ['nation:empire']")).matches("(?s).*(Empire|Rome|Caesar).*"));
        Map<String, Marker> without = layer(TownLayer.NATIONS, "hide: ['town:Pine Hill']");
        Assertions.assertFalse(without.toString().contains("Pine"));
        Assertions.assertTrue(without.get(ISLES.toString()).detail().contains("**Towns:** 1\n**Residents:** 12\n**Size:** 13 plots"),
                "a number would tell that there is another one");
        Assertions.assertEquals(Set.of("Oakford", "Outpost of Oakford"), labels(layer(TownLayer.TOWNS, "only: ['town:OAKFORD']")));
        Assertions.assertFalse(layer(TownLayer.TOWNS, "only: ['town:Oakford']").toString().contains("Northern"));
        Assertions.assertEquals(Set.of("Rome", "Empire"), labels(layer(TownLayer.TOWNS, "only: ['nation:" + EMPIRE + "']")));
        Assertions.assertEquals(Set.of(), labels(layer(TownLayer.TOWNS, "hide: ['world:World']")));
        Assertions.assertEquals(Set.of("Oakford", "Northern Isles"), labels(show(List.of(CAPITAL), "only: ['world:world_nether']")
                .get("world_nether").get(TownLayer.TOWNS)));
        Assertions.assertTrue(show(List.of(CAPITAL), "only: ['world:world_nether']").get("world_nether").get(TownLayer.TOWNS)
                .get(OAKFORD.toString()).detail().contains("**Size:** 1 plot\n"), "nothing tells of land in worlds that are left out");
        Assertions.assertFalse(labels(layer(TownLayer.TOWNS, "hide: ['minecraft:overworld/town:rome']")).contains("Rome"));
    }

    private static Map<String, Map<TownLayer, Map<String, Marker>>> withPlots(String... lines) throws ConfigurateException {
        UUID group = new UUID(9, 9);
        TownFacts town = town(facts(OAKFORD, "Oakford", 1, "Steve", true, List.of(), List.of()), null, false, null, Map.of("world", land(0, 0, 9, 9,
                plot(0, 0, "Shop", "", null, null), plot(1, 0, "Shop", "", null, null), plot(3, 0, "Shop", "*Bakery*", 50.0, null),
                plot(5, 5, "Default", "", 10.0, group), plot(6, 5, "Default", "", 10.0, group), plot(8, 5, "Default", "", 10.0, group),
                plot(5, 7, "Default", "", 7.5, null), plot(6, 7, "Default", "", 7.5, null),
                plot(0, 8, "Jail", "", null, null), plot(1, 8, "Spaceport", "", null, null))));
        return show(List.of(town), lines);
    }

    @Test
    void plotsOfTheSameKindSideBySideAreOne() throws ConfigurateException {
        Map<String, Marker> plots = withPlots().get("world").get(TownLayer.PLOTS);
        Assertions.assertEquals(Set.of("0,0", "3,0"), plots.keySet());
        Assertions.assertEquals("Shop", plots.get("0,0").label());
        Assertions.assertEquals("**Town:** Oakford", plots.get("0,0").detail());
        Assertions.assertEquals("**Name:** \\*Bakery\\*\n**Town:** Oakford", plots.get("3,0").detail());
        Assertions.assertEquals(0xE8590C, plots.get("0,0").colour());
        Assertions.assertEquals(600, plots.get("0,0").farthest());
    }

    @Test
    void whatIsSoldTogetherHasOnePriceAndEachOtherPlotItsOwn() throws ConfigurateException {
        Map<String, Marker> sale = withPlots().get("world").get(TownLayer.FOR_SALE);
        Assertions.assertEquals(Set.of("3,0", "5,5", "8,5", "5,7", "6,7"), sale.keySet());
        Assertions.assertEquals("Plot for sale", sale.get("5,7").label());
        Assertions.assertEquals("**Price:** $7.50\n**Town:** Oakford", sale.get("5,7").detail());
        Assertions.assertEquals("**Price:** $50\n**Kind:** Shop\n**Name:** \\*Bakery\\*\n**Town:** Oakford", sale.get("3,0").detail());
        Assertions.assertEquals("3 plots", withPlots("texts: {plot-details: ['{size}']}").get("world").get(TownLayer.FOR_SALE).get("8,5").detail());
    }

    @Test
    void kindsOfPlotsCanBeSwitchedAndNamed() throws ConfigurateException {
        Assertions.assertEquals(Set.of("Jail", "Shop"), labels(withPlots("plots: {jail: true}").get("world").get(TownLayer.PLOTS)));
        Assertions.assertEquals(Set.of("Spaceport", "Shop"), labels(withPlots("plots: {others: true}").get("world").get(TownLayer.PLOTS)));
        Map<String, Marker> own = withPlots("plots: {spaceport: true, shop: false}", "colours: {spaceport: '#010203'}", "texts: {kinds: {SpacePort: Rockets}}")
                .get("world").get(TownLayer.PLOTS);
        Assertions.assertEquals(Set.of("Rockets"), labels(own));
        Assertions.assertEquals(0x010203, own.get("1,8").colour());
        Assertions.assertEquals(Map.of(), withPlots("plots: {for-sale: false}").get("world").get(TownLayer.FOR_SALE));
        Assertions.assertTrue(withPlots("residents: true").get("world").get(TownLayer.PLOTS).get("0,0").detail().contains("**Owner:** Olga"));
    }

    @Test
    void theLandOfEachWorldIsKeptApartAndLandThatStayedIsNotMadeAnew() throws ConfigurateException {
        TownMarkers markers = new TownMarkers(settings(new ArrayList<>()), Map.of(), ZoneOffset.UTC, Messages.english(), (world, x, z) -> 80);
        MarkerGroups<Object> on = new MarkerGroups<>();
        Map<TownLayer, ShownLayer> layers = layers();
        show(markers, on, layers, List.of(CAPITAL), NATIONS);
        Map<String, Map<TownLayer, Map<String, Marker>>> before = shown(layers);
        Assertions.assertEquals(Set.of(OAKFORD.toString(), OAKFORD + "/0,0", ISLES.toString()), before.get("world_nether").get(TownLayer.TOWNS).keySet());
        layers.values().forEach(ShownLayer::takeChanges);
        show(markers, on, layers, List.of(CAPITAL), NATIONS);
        Assertions.assertEquals(0, layers.values().stream().mapToInt(ShownLayer::takeChanges).sum());
        // Another number of residents changes the card of the town and of its nation, but no land
        TownFacts larger = town(facts(OAKFORD, "Oakford", 0x112233, "Alex", true, List.of(), List.of()), ISLES, true, null, CAPITAL.land());
        show(markers, on, layers, List.of(larger), NATIONS);
        Map<String, Marker> after = shown(layers).get("world").get(TownLayer.TOWNS);
        Assertions.assertTrue(after.get(OAKFORD.toString()).detail().contains("Alex"));
        Assertions.assertSame(((Shape.Ground) before.get("world").get(TownLayer.TOWNS).get(OAKFORD + "/0,0").shape()).corners(),
                ((Shape.Ground) after.get(OAKFORD + "/0,0").shape()).corners());
    }

    /** What the owner does not want to show any more has to go, although no town has changed. */
    @Test
    void withOtherSettingsAllIsMadeAnew() throws ConfigurateException {
        MarkerGroups<Object> on = new MarkerGroups<>();
        Map<TownLayer, ShownLayer> layers = layers();
        List<TownFacts> towns = List.of(CAPITAL, HIDDEN_SPAWN, RUINED, ENEMY);
        show(new TownMarkers(settings(new ArrayList<>(), "residents: true", "texts: {town-details: ['{names}']}"), Map.of(), ZoneOffset.UTC,
                Messages.english(), (world, x, z) -> 80), on, layers, towns, NATIONS);
        Assertions.assertTrue(shown(layers).toString().contains("Zoe"));
        show(new TownMarkers(settings(new ArrayList<>()), Map.of(), ZoneOffset.UTC, Messages.english(), (world, x, z) -> 80), on, layers, towns, NATIONS);
        Assertions.assertFalse(shown(layers).toString().contains("Zoe"));
    }

    /** Towns and nations are founded, renamed, moved, joined and removed, become allies and sell plots. */
    @Test
    void whatIsNotMadeAnewIsTheSameAsWhenAllIsMadeAnew() throws ConfigurateException {
        for (String[] lines : new String[][] {{}, {"residents: true", "hide: ['town:name1', 'nation:name2']"}}) {
            Random random = new Random(5);
            double[] height = {80};
            TownMarkers markers = new TownMarkers(settings(new ArrayList<>(), lines), Map.of(), ZoneOffset.UTC, Messages.english(), (world, x, z) -> height[0]);
            MarkerGroups<Object> on = new MarkerGroups<>();
            Map<TownLayer, ShownLayer> layers = layers();
            Map<Integer, TownFacts> towns = new HashMap<>();
            Map<Integer, NationFacts> nations = new HashMap<>();
            for (int round = 0; round < 200; round++) {
                int number = random.nextInt(8);
                Facts facts = facts(new UUID(random.nextInt(3) + 20, number), "name" + random.nextInt(3), random.nextInt(2), "Steve", random.nextBoolean(),
                        List.of(new UUID(20, random.nextInt(8))), List.of());
                if (random.nextInt(4) == 0) {
                    towns.remove(number);
                } else if (random.nextInt(3) == 0) {
                    nations.put(number % 3, new NationFacts(new Facts(new UUID(40, number % 3), facts.name(), 5, null, 0, 0, true, true, true, true, null, null,
                            null, List.of(), Map.of(), List.of(), List.of()), new UUID(20, number)));
                } else {
                    TownFacts.Land here = land(number * 10, 0, 1 + random.nextInt(2), 2, plot(number * 10, 0, "Shop", "", random.nextBoolean() ? 5. : null, null));
                    towns.put(number, town(facts, random.nextBoolean() ? new UUID(40, random.nextInt(3)) : null, random.nextBoolean(), null,
                            random.nextBoolean() ? Map.of("world", here) : Map.of("world", here, "world_nether", land(0, number * 10, 1, 1))));
                }
                if (random.nextInt(20) == 0) {
                    height[0]++;
                }
                show(markers, on, layers, List.copyOf(towns.values()), List.copyOf(nations.values()));
                Map<TownLayer, ShownLayer> anew = layers();
                show(new TownMarkers(settings(new ArrayList<>(), lines), Map.of(), ZoneOffset.UTC, Messages.english(), (world, x, z) -> height[0]), new MarkerGroups<>(),
                        anew, List.copyOf(towns.values()), List.copyOf(nations.values()));
                Assertions.assertEquals(shown(anew), shown(layers));
            }
        }
    }

    @Test
    void aFileWithoutAnythingMeansTheSameAsTheOneOfThisVersionAndNonsenseIsTold() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        Assertions.assertEquals(settings(problems), TownSettings.read(BasicConfigurationNode.root(), problems::add));
        Assertions.assertEquals(List.of(), problems);
        TownSettings settings = settings(problems, "colours: {shop: red}", "currency: coins", "read-again-after: 0", "only: 5");
        Assertions.assertEquals(2, problems.size(), problems.toString());
        Assertions.assertEquals(1, settings.secondsBetweenAll());
        Assertions.assertEquals(0xE8590C, settings.plots().colour("SHOP"));
    }
}
