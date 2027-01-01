package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class LandMarkersTest {

    private static final Where WORLD = new Where(Key.key("overworld"), "world");
    private static final Where NETHER = new Where(Key.key("the_nether"), "world_nether");
    private static final UUID STEVE = new UUID(1, 1);
    private static final UUID ALEX = new UUID(2, 2);
    private static final UUID ZOE = new UUID(3, 3);
    private static final long NEW_YEAR = 1_767_225_600_000L;
    private static final Function<UUID, @Nullable String> PLAYERS = Map.of(STEVE, "Steve", ALEX, "Alex", ZOE, "Zoe")::get;
    private static final Map<Integer, String> RINGS = Map.of(0x2F9E44, "land", 0xF2B01E, "capital", 0x9C36B5, "admin-land", 0x8D6E53, "camp");

    private static Facts facts(String id, String name, Integer colour, UUID owner, int members, List<String> allies) {
        return new Facts(id, name, name.equals("Oakford") ? "OAK" : "", colour, owner, members, NEW_YEAR, "Village", 1234.5, List.of(STEVE, ZOE), allies, List.of());
    }

    private static LandFacts land(Facts facts, LandFacts.Kind kind, String nation, boolean isPublic, Map<String, Blocks> chunks) {
        return new LandFacts(facts, kind, kind != LandFacts.Kind.ADMIN, nation,
                isPublic ? new LandFacts.Spot("world", 5, 70, 6) : null, "Shops", facts.name().equals("Oakford") ? "Home of *old* trees" : facts.name(), new ItemIcon(new ItemLook("minecraft:" + facts.id(), "gui", 0, -1), ""), 20.0, chunks);
    }

    private static Blocks chunks(int x, int z, int wide, int high) {
        return Blocks.of(LongStream.range(0, (long) wide * high).map(i -> Blocks.at(x + (int) (i % wide), z + (int) (i / wide))).toArray());
    }

    private static final LandFacts OAKFORD = land(facts("oak", "Oakford", 0x112233, STEVE, 3, List.of("hill", "rome")),
            LandFacts.Kind.LAND, "isles", true, Map.of("world", Blocks.together(List.of(chunks(0, 0, 3, 3), chunks(40, 40, 2, 1))), "world_nether", chunks(0, 0, 1, 1)));
    private static final LandFacts PINE_HILL = land(facts("hill", "Pine Hill", null, ALEX, 2, List.of()),
            LandFacts.Kind.LAND, "isles", false, Map.of("world", chunks(3, 0, 2, 2)));
    private static final LandFacts LONELY = land(facts("lonely", "Lonely", 0x445566, ZOE, 1, List.of()),
            LandFacts.Kind.LAND, null, false, Map.of("world", chunks(-9, -9, 1, 1)));
    private static final LandFacts CAMP = land(facts("camp", "Chests", null, ZOE, 1, List.of()),
            LandFacts.Kind.CAMP, null, false, Map.of("world", chunks(-30, 0, 1, 1)));
    private static final LandFacts ARENA = land(facts("arena", "Arena", null, null, 0, List.of()),
            LandFacts.Kind.ADMIN, "empire", false, Map.of("world", chunks(-40, 0, 1, 1)));
    private static final LandFacts ROME = land(facts("rome", "Rome", 0x777777, ALEX, 4, List.of()),
            LandFacts.Kind.LAND, "empire", false, Map.of("world", chunks(-20, 0, 2, 2)));
    private static final List<LandFacts> ALL = List.of(OAKFORD, PINE_HILL, LONELY, CAMP, ARENA, ROME);
    private static final List<NationFacts> NATIONS = List.of(
            new NationFacts(facts("isles", "Northern Isles", 0xAABBCC, STEVE, 5, List.of("empire")), "oak"),
            new NationFacts(facts("empire", "Empire", 0x010101, null, 6, List.of()), "arena"));

    private static LandFacts listed(LandFacts land) {
        return new LandFacts(land.facts(), land.kind(), true, land.nation(), land.spawn(), land.category(), land.title(), land.icon(), land.upkeep(),
                land.chunks());
    }

    /** The settings that come with the module, with these lines in place of theirs. */
    static LandSettings settings(List<String> problems, String... lines) throws ConfigurateException {
        ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(LandMarkersTest.class.getResourceAsStream("/config.yml")), StandardCharsets.UTF_8))).build().load();
        ConfigurationNode own = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return LandSettings.read(own.mergeFrom(bundled), problems::add);
    }

    private static LandMarkers markers(String... lines) throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        LandMarkers markers = new LandMarkers(settings(problems, lines), Map.of("land", "own:land", "capital", "own:capital",
                "admin-land", "own:admin-land", "camp", "own:camp"),
                (icon, colour, hasCrown) -> icon.look().item().endsWith("hill") ? null : RINGS.get(colour) + " with " + icon.look().item(), ZoneOffset.UTC, Messages.english(), (world, x, z) -> 80,
                new Names(PLAYERS));
        Assertions.assertEquals(List.of(), problems);
        return markers;
    }

    private static Map<String, Map<LandLayer, Map<String, Marker>>> show(List<LandFacts> lands, String... lines) throws ConfigurateException {
        Map<LandLayer, ShownLayer> layers = layers();
        show(markers(lines), new MarkerGroups<>(), layers, lands, NATIONS);
        return shown(layers);
    }

    private static Map<LandLayer, ShownLayer> layers() {
        return Arrays.stream(LandLayer.values()).collect(Collectors.toMap(layer -> layer, layer -> new ShownLayer()));
    }

    private static void show(LandMarkers markers, MarkerGroups<Object> on, Map<LandLayer, ShownLayer> layers, List<LandFacts> lands, List<NationFacts> nations) {
        markers.show(on, new HashMap<>(layers), List.of(WORLD, NETHER), lands, nations);
    }

    /** By the name of the world. */
    private static Map<String, Map<LandLayer, Map<String, Marker>>> shown(Map<LandLayer, ShownLayer> layers) {
        return Stream.of(WORLD, NETHER).collect(Collectors.toMap(Where::name, world -> layers.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, layer -> Map.copyOf(layer.getValue().in(world.world()))))));
    }

    private static Map<String, Marker> layer(LandLayer layer, String... lines) throws ConfigurateException {
        return show(ALL, lines).get("world").get(layer);
    }

    private static Set<String> labels(Map<String, Marker> markers) {
        return markers.values().stream().map(Marker::label).collect(Collectors.toSet());
    }

    private static String everything(String... lines) throws ConfigurateException {
        return show(ALL, lines).toString();
    }

    @Test
    void eachKindOfLandHasTheIconThatTheOwnerWants() throws ConfigurateException {
        Map<String, Marker> all = layer(LandLayer.LANDS, "{camps: true, admin-lands: all, icons: {land: land, camp: from-lands, capital: '#102030'}}");
        Assertions.assertEquals("own:land", all.get("lonely").icon());
        Assertions.assertEquals("camp with minecraft:camp", all.get("camp").icon());
        Assertions.assertEquals("dot", all.get("oak").icon());
        Assertions.assertEquals("capital with minecraft:arena", layer(LandLayer.LANDS, "admin-lands: all").get("arena").icon());
    }

    @Test
    void whoIsAskedForSkinsIsUpToTheOwner() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        SkinWebsites usual = new SkinWebsites("https://playerdb.co/api/player/minecraft/{player}", "https://crafthead.net/skin/{skin}");
        Assertions.assertEquals(usual, settings(problems).skinWebsites());
        Assertions.assertEquals(new SkinWebsites("http://127.0.0.1:80/{player}?a=b", usual.skins()),
                settings(problems, "heads-from: 'http://127.0.0.1:80/{player}?a=b'").skinWebsites());
        Assertions.assertEquals(SkinWebsites.NONE, settings(problems, "heads-from: none\nskins-from: none").skinWebsites());
        Assertions.assertEquals(List.of(), problems);
        for (String wrong : List.of("https://example.org/", "file:///{player}", "https://exa mple.org/{player}", "{player}")) {
            Assertions.assertEquals(usual, settings(problems, "heads-from: '" + wrong + "'").skinWebsites());
        }
        Assertions.assertEquals(4, problems.size());
    }

    @Test
    void aLandHasItsAreasItsIconAndItsCard() throws ConfigurateException {
        Map<String, Marker> lands = layer(LandLayer.LANDS);
        Marker area = lands.get("oak/0,0");
        Marker icon = lands.get("oak");
        Assertions.assertInstanceOf(Shape.Ground.class, area.shape());
        Assertions.assertEquals(Set.of(new Shape.Corner(0, 0), new Shape.Corner(48, 0), new Shape.Corner(48, 48), new Shape.Corner(0, 48)),
                Set.copyOf(((Shape.Ground) area.shape()).corners()), "a chunk is 16 blocks wide");
        Assertions.assertTrue(lands.containsKey("oak/40,40"), "land that lies apart");
        Assertions.assertEquals(0x112233, area.colour());
        Assertions.assertEquals("capital with minecraft:oak", icon.icon());
        Assertions.assertEquals("Oakford", icon.label());
        Assertions.assertEquals("""
                Home of \\*old\\* trees
                **Tag:** OAK
                **Nation:** Northern Isles
                **Owner:** Steve
                **Members:** 3
                **Size:** 12 chunks
                **Level:** Village
                **Category:** Shops
                **Founded:** 2026-01-01
                **Open to visitors:** yes
                **Go there:** /lands spawn Oakford""", icon.detail());
        Assertions.assertEquals(icon.detail(), area.detail(), "so that the search lists the land only once");
        Assertions.assertEquals(12, icon.importance());
        Assertions.assertEquals(5000, icon.farthest());
        Assertions.assertEquals("own:land", lands.get("hill").icon(), "nobody can draw that one");
        Assertions.assertTrue(lands.get("hill").detail().startsWith("**"), "a title that is only the name says nothing");
    }

    @Test
    void aGapInTheLandIsAHole() throws ConfigurateException {
        Blocks ring = Blocks.together(List.of(chunks(0, 0, 3, 1), chunks(0, 1, 1, 1), chunks(2, 1, 1, 1), chunks(0, 2, 3, 1)));
        LandFacts land = land(LONELY.facts(), LandFacts.Kind.LAND, null, false, Map.of("world", ring));
        Marker area = show(List.of(land)).get("world").get(LandLayer.LANDS).get("lonely/0,0");
        Assertions.assertEquals(1, ((Shape.Ground) area.shape()).holes().size());
        Assertions.assertTrue(area.detail().contains("**Size:** 8 chunks"));
    }

    @Test
    void nobodyLearnsOfMoneyOrMembersUntilTheOwnerSaysSo() throws ConfigurateException {
        String details = "texts: {land-details: ['{bank}', '{upkeep}', '{names}'], nation-details: ['{bank}', '{names}']}";
        for (Marker marker : layer(LandLayer.NATIONS, details).values()) {
            Assertions.assertEquals("", marker.detail());
        }
        Assertions.assertEquals("$1,234.50\n$20\nSteve, Zoe", layer(LandLayer.LANDS, details, "money: true", "members: true").get("oak").detail());
        Assertions.assertFalse(everything().contains("1,234") || everything().contains("Who is in it"));
    }

    @Test
    void ownersCanBeLeftOut() throws ConfigurateException {
        String all = everything("owners: false");
        Assertions.assertTrue(all.contains("Oakford"));
        Assertions.assertFalse(all.contains("Steve") || all.contains("Alex") || all.contains("Zoe"));
    }

    @Test
    void aSpawnShowsOnlyWhenItIsPublic() throws ConfigurateException {
        Map<String, Marker> lands = layer(LandLayer.LANDS);
        Assertions.assertEquals(new Shape.Point(5, 71, 6), lands.get("oak").shape());
        Marker hidden = lands.get("hill");
        Assertions.assertEquals(new Shape.Point(56, 81, 8), hidden.shape(), "the middle of its land");
        Assertions.assertFalse(hidden.detail().contains("/lands spawn"));
        Assertions.assertTrue(hidden.detail().contains("**Open to visitors:** no"));
        Assertions.assertEquals(new Shape.Point(8, 81, 8), show(ALL).get("world_nether").get(LandLayer.LANDS).get("oak").shape(),
                "its spawn is in another world");
    }

    @Test
    void theNameForTheCommandHasNoSpaces() throws ConfigurateException {
        LandFacts land = land(PINE_HILL.facts(), LandFacts.Kind.LAND, null, true, PINE_HILL.chunks());
        Assertions.assertTrue(show(List.of(land)).get("world").get(LandLayer.LANDS).get("hill").detail().endsWith("/lands spawn Pine_Hill"));
    }

    @Test
    void theOtherWordsWorkAndWhatPlayersWroteIsPlain() throws ConfigurateException {
        LandFacts land = land(facts("oak", "*Oak*", null, STEVE, 3, List.of("hill", "empire", "gone")), LandFacts.Kind.LAND, "isles", false,
                OAKFORD.chunks());
        Marker marker = show(List.of(land, PINE_HILL), "texts: {land: 'Land', land-details: ['{land}', '{area} {world}', 'Capital of {capital}',"
                + " 'With {allies}', 'Against {enemies}']}").get("world").get(LandLayer.LANDS).get("oak");
        Assertions.assertEquals("\\*Oak\\*\n3,072 world\nCapital of Northern Isles\nWith Pine Hill", marker.detail());
    }

    @Test
    void theMapByNationJoinsTheLandOfItsLands() throws ConfigurateException {
        Map<String, Marker> nations = layer(LandLayer.NATIONS);
        Marker area = nations.get("isles/0,0");
        Assertions.assertEquals(0xAABBCC, area.colour());
        Assertions.assertEquals("Northern Isles", area.label());
        Assertions.assertEquals("**Owner:** Steve\n**Capital:** Oakford\n**Lands:** 2\n**Members:** 5\n**Size:** 16 chunks\n**Level:** Village\n"
                + "**Founded:** 2026-01-01", area.detail());
        Assertions.assertFalse(nations.containsKey("oak/0,0"), "no land has an area of its own there");
        Assertions.assertFalse(nations.containsKey("isles/3,0"), "land side by side is one piece");
        Assertions.assertEquals(0x868E96, nations.get("lonely/-9,-9").colour(), "a land without a nation");
        Assertions.assertEquals(layer(LandLayer.LANDS).get("oak"), nations.get("oak"), "the same icons in both");
    }

    @Test
    void namesOfNationsShowFromFarAwayAndBeforeAllOthers() throws ConfigurateException {
        Map<String, Marker> lands = layer(LandLayer.LANDS);
        Marker nation = lands.get("isles");
        Assertions.assertEquals("none", nation.icon());
        Assertions.assertEquals(3000, nation.nearest());
        Assertions.assertEquals(lands.get("oak").shape(), nation.shape(), "at its capital");
        Assertions.assertTrue(nation.importance() > lands.values().stream().filter(marker -> !marker.icon().equals("none"))
                .mapToInt(Marker::importance).max().orElseThrow());
    }

    @Test
    void coloursAreThoseOfLandsOrStayTheSame() throws ConfigurateException {
        Assertions.assertEquals(OwnColour.of("hill"), layer(LandLayer.LANDS).get("hill/3,0").colour());
        Assertions.assertEquals(OwnColour.of("oak"), layer(LandLayer.LANDS, "colours: {of-lands: false}").get("oak/0,0").colour());
        Assertions.assertEquals(OwnColour.of("isles"), layer(LandLayer.NATIONS, "colours: {of-lands: false}").get("isles/0,0").colour());
        Assertions.assertEquals(0x9C36B5, layer(LandLayer.LANDS, "admin-lands: all").get("arena/-40,0").colour());
        Assertions.assertEquals(0x010203, layer(LandLayer.LANDS, "admin-lands: all", "colours: {admin-lands: '#010203'}")
                .get("arena/-40,0").colour());
    }

    @Test
    void campsAndWhatLandsDoesNotListAreLeftOut() throws ConfigurateException {
        Assertions.assertEquals(Set.of("Oakford", "Pine Hill", "Lonely", "Rome", "Northern Isles"), labels(layer(LandLayer.LANDS)));
        Assertions.assertFalse(everything().matches("(?s).*(Chests|Arena|Empire).*"), "Lands lists no nation either whose capital is not listed");
        Assertions.assertEquals(0x868E96, layer(LandLayer.NATIONS).get("rome/-20,0").colour(), "as if it had no nation");
        Marker arena = show(List.of(listed(ARENA), ROME)).get("world").get(LandLayer.LANDS).get("arena");
        Assertions.assertTrue(arena.detail().startsWith("**Nation:** Empire\n**Size:** 1 chunk\n"), arena.detail());
        Assertions.assertFalse(labels(show(List.of(listed(ARENA)), "admin-lands: none").get("world").get(LandLayer.LANDS)).contains("Arena"));
        Marker camp = layer(LandLayer.LANDS, "camps: true").get("camp");
        Assertions.assertEquals("own:camp", camp.icon());
        LandFacts alone = land(ARENA.facts(), LandFacts.Kind.ADMIN, null, false, ARENA.chunks());
        Assertions.assertEquals("admin-land with minecraft:arena", show(List.of(alone), "admin-lands: all").get("world").get(LandLayer.LANDS).get("arena").icon());
    }

    @Test
    void whatIsHiddenIsNowhereNotEvenOnTheCardsOfOthers() throws ConfigurateException {
        Map<String, Marker> without = layer(LandLayer.NATIONS, "hide: ['land:PINE HILL']", "texts: {land-details: ['{allies}']}");
        Assertions.assertFalse(without.toString().contains("Pine"));
        Assertions.assertTrue(without.get("isles").detail().contains("**Lands:** 1\n**Size:** 12 chunks"),
                "a number of members would tell that there is another one");
        Assertions.assertEquals(without.keySet(), layer(LandLayer.NATIONS, "hide: ['land:hill']").keySet(), "by its id as well");
        Assertions.assertFalse(everything("hide: ['nation:northern_isles']").matches("(?s).*(Northern|Oakford|Pine).*"));
        Assertions.assertEquals(Set.of("Oakford"), labels(layer(LandLayer.LANDS, "only: ['land:OAKFORD']")));
        Assertions.assertEquals("land with minecraft:oak", layer(LandLayer.LANDS, "only: ['land:oakford']").get("oak").icon(), "nothing tells of its nation");
        Assertions.assertEquals(Set.of("Oakford", "Northern Isles"), labels(layer(LandLayer.LANDS, "only: [steve]")));
        Assertions.assertEquals(Set.of("Pine Hill", "Rome", "Lonely"), labels(layer(LandLayer.LANDS, "hide: ['" + STEVE + "']")));
        Assertions.assertFalse(everything("hide: [Steve]").matches("(?s).*(Steve|Oakford|Northern).*"));
        Assertions.assertEquals(Set.of(), labels(layer(LandLayer.LANDS, "hide: ['world:World']")));
        Assertions.assertTrue(show(ALL, "only: ['world:world_nether']").get("world_nether").get(LandLayer.LANDS).get("oak").detail()
                .contains("**Size:** 1 chunk\n"), "nothing tells of land in worlds that are left out");
    }

    @Test
    void landThatStayedIsNotMadeAnewAndAWorldWithoutLandIsEmptied() throws ConfigurateException {
        LandMarkers markers = markers();
        MarkerGroups<Object> on = new MarkerGroups<>();
        Map<LandLayer, ShownLayer> layers = layers();
        show(markers, on, layers, List.of(OAKFORD), NATIONS);
        Map<String, Map<LandLayer, Map<String, Marker>>> before = shown(layers);
        Assertions.assertEquals(Set.of("oak", "oak/0,0", "isles"), before.get("world_nether").get(LandLayer.LANDS).keySet());
        layers.values().forEach(ShownLayer::takeChanges);
        show(markers, on, layers, List.of(OAKFORD), NATIONS);
        Assertions.assertEquals(0, layers.values().stream().mapToInt(ShownLayer::takeChanges).sum());
        LandFacts renamed = land(facts("oak", "Old Oakford", 0x112233, STEVE, 3, List.of()), LandFacts.Kind.LAND, "isles", true, OAKFORD.chunks());
        show(markers, on, layers, List.of(renamed), NATIONS);
        Assertions.assertSame(((Shape.Ground) before.get("world").get(LandLayer.LANDS).get("oak/0,0").shape()).corners(),
                ((Shape.Ground) shown(layers).get("world").get(LandLayer.LANDS).get("oak/0,0").shape()).corners());
        show(markers, on, layers, List.of(), NATIONS);
        Assertions.assertEquals(Map.of(LandLayer.LANDS, Map.of(), LandLayer.NATIONS, Map.of()), shown(layers).get("world"));
    }

    /** Lands and nations are founded, renamed, moved, joined, hidden and removed, get icons and become allies. */
    @Test
    void whatIsNotMadeAnewIsTheSameAsWhenAllIsMadeAnew() throws ConfigurateException {
        for (String[] lines : new String[][] {{}, {"members: true", "money: true", "admin-lands: listed", "hide: ['land:name1', 'nation:name2']"}}) {
            Random random = new Random(5);
            LandMarkers markers = markers(lines);
            MarkerGroups<Object> on = new MarkerGroups<>();
            Map<LandLayer, ShownLayer> layers = layers();
            Map<Integer, LandFacts> lands = new HashMap<>();
            Map<Integer, NationFacts> nations = new HashMap<>();
            for (int round = 0; round < 300; round++) {
                int number = random.nextInt(8);
                String name = "name" + random.nextInt(3);
                if (random.nextInt(4) == 0) {
                    lands.remove(number);
                } else if (random.nextInt(3) == 0) {
                    nations.put(number % 3, new NationFacts(facts("nation" + number % 3, name, 5, ZOE, 2, List.of("land" + random.nextInt(8))),
                            "land" + random.nextInt(8)));
                } else {
                    Blocks here = chunks(number * 10, 0, 1 + random.nextInt(2), 2);
                    lands.put(number, land(facts("land" + number, name, random.nextInt(2), random.nextBoolean() ? STEVE : ALEX, random.nextInt(2),
                            List.of("land" + random.nextInt(8), "nation" + random.nextInt(3))), LandFacts.Kind.values()[random.nextInt(3)],
                            random.nextBoolean() ? "nation" + random.nextInt(3) : null, random.nextBoolean(),
                            random.nextBoolean() ? Map.of("world", here) : Map.of("world", here, "world_nether", chunks(0, number * 10, 1, 1))));
                }
                show(markers, on, layers, List.copyOf(lands.values()), List.copyOf(nations.values()));
                Map<LandLayer, ShownLayer> anew = layers();
                show(markers(lines), new MarkerGroups<>(), anew, List.copyOf(lands.values()), List.copyOf(nations.values()));
                Assertions.assertEquals(shown(anew), shown(layers));
            }
        }
    }

    @Test
    void aFileWithoutAnythingMeansTheSameAsTheOneOfThisVersionAndNonsenseIsTold() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        Assertions.assertEquals(settings(problems), LandSettings.read(BasicConfigurationNode.root(), problems::add));
        Assertions.assertEquals(List.of(), problems);
        LandSettings settings = settings(problems, "colours: {admin-lands: red}", "currency: coins", "read-again-after: 0", "admin-lands: some",
                "show-changes-every: 10m");
        Assertions.assertEquals(4, problems.size(), problems.toString());
        Assertions.assertEquals(1, settings.secondsBetweenAll());
        Assertions.assertEquals(0, settings.secondsHeld());
        Assertions.assertEquals(0, settings(problems, "show-changes-every: -5").secondsHeld());
        Assertions.assertEquals(5, problems.size(), "whoever wants changes to wait has to hear that they do not");
        Assertions.assertEquals(600, settings(problems, "show-changes-every: 600").secondsHeld());
        Assertions.assertEquals(5, problems.size());
        Assertions.assertEquals(0x9C36B5, settings.colourOfAdminLands());
        Assertions.assertEquals(LandSettings.AdminLands.LISTED, settings.adminLands());
    }
}
