package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class WarpMarkersTest {

    private static final UUID STEVE = new UUID(1, 2);
    private static final Place BAKERY = new Place(1, "&6Old <bold>Bakery</bold>", "OldBakery", STEVE, "Steve",
            List.of(new Place.Category("food", "&aFood & drink")), "&#ff0000Fresh *bread*", 10, 64, -20, 1234, 4.46, 12,
            "&e★★★★&7☆", 3, 1250, 86_400_000L, null, false, false, true);
    private static final Place SPAWN = new Place(2, "Spawn", "Spawn", null, "Server", List.of(), "", 0, 70, 0, 0, 0, 0, "", 0,
            0, 0, "&dCome here", false, false, true);
    private static final Place CLUB = new Place(3, "Club", "Club", STEVE, "Steve", List.of(), "", 5, 60, 5, 0, 0, 0, "", 0,
            2.5, 0, null, true, true, false);
    private static final Place WITH_PASSWORD = new Place(4, "Vault", "Vault", STEVE, "Steve", List.of(), "", 5, 60, 5, 0, 0, 0, "", 0,
            0, 0, null, true, false, false);
    private static final Place WITH_INVITATION = new Place(5, "Party", "Party", STEVE, "Steve", List.of(), "", 5, 60, 5, 0, 0, 0, "", 0,
            0, 0, null, false, true, false);

    /** The settings that come with the module, with these lines in place of theirs. */
    static WarpSettings settings(List<String> problems, String... lines) throws ConfigurateException {
        ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(WarpMarkersTest.class.getResourceAsStream("/config.yml")),
                StandardCharsets.UTF_8))).build().load();
        ConfigurationNode own = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return WarpSettings.read(own.mergeFrom(bundled), problems::add);
    }

    private static Map<String, Marker> show(String... lines) throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        WarpMarkers markers = new WarpMarkers(settings(problems, lines), Map.of("warp", "own:warp"), ZoneOffset.UTC, Messages.english());
        Map<String, Marker> shown = new HashMap<>();
        for (Place warp : List.of(BAKERY, SPAWN, CLUB, WITH_PASSWORD, WITH_INVITATION)) {
            Marker marker = markers.of(List.of("world", "minecraft:overworld"), warp);
            if (marker != null) {
                shown.put(String.valueOf(warp.id()), marker);
            }
        }
        Assertions.assertEquals(List.of(), problems);
        return shown;
    }

    @Test
    void aWarpSaysAllThatIsKnownOfIt() throws ConfigurateException {
        Marker bakery = show().get("1");
        Assertions.assertEquals("Old Bakery", bakery.label());
        Assertions.assertEquals("""
                Fresh \\*bread\\*
                **Owner:** Steve
                **Category:** Food & drink
                **Rating:** 4.5 ★★★★☆ (12)
                **Visits:** 1,234
                **Favourite of:** 3
                **Price:** 1,250
                **Created:** 1970-01-02
                **Go there:** /pw OldBakery""", bakery.detail());
        Assertions.assertEquals("own:warp", bakery.icon());
    }

    @Test
    void pricesCanHaveACurrency() throws ConfigurateException {
        Assertions.assertTrue(show("currency: '{amount} coins'").get("1").detail().contains("**Price:** 1,250 coins\n"));
    }

    @Test
    void ownersCanBeLeftOut() throws ConfigurateException {
        Assertions.assertFalse(show("owners: false").toString().contains("Steve"));
    }

    @Test
    void whatNobodyDidYetIsLeftOut() throws ConfigurateException {
        Assertions.assertEquals("**Owner:** Server\n**Visits:** 0\n**Sponsored:** Come here\n**Go there:** /pw Spawn", show().get("2").detail());
    }

    @Test
    void warpsThatNotEverybodyCanUseShowOnlyWhenAskedFor() throws ConfigurateException {
        Assertions.assertEquals(Set.of("1", "2"), show().keySet());
        Assertions.assertEquals(Set.of("1", "2", "3", "4", "5"), show("restricted: true").keySet());
        Assertions.assertTrue(show("restricted: true").get("3").detail().contains("**Needs:** a password and an invitation"));
        Assertions.assertEquals(Set.of("1", "2"), show("restricted: true", "unsafe: false").keySet());
        Assertions.assertEquals(Set.of("1"), show("server-warps: false").keySet());
    }

    @Test
    void warpsCanBeLeftOut() throws ConfigurateException {
        for (String entry : List.of("steve", STEVE.toString(), "category:Food", "warp:oldbakery", "world/Steve",
                "minecraft:overworld/steve")) {
            Assertions.assertEquals(Set.of("2"), show("hide: ['" + entry + "']").keySet(), entry);
        }
        Assertions.assertEquals(Set.of("2"), show("only: [server]").keySet());
        Assertions.assertEquals(Set.of(), show("hide: ['world:World']").keySet());
        Assertions.assertEquals(Set.of("1"), show("only: ['world:world']", "hide: [server]").keySet());
        Assertions.assertEquals(Set.of(), show("only: ['world:world_nether', 'world_nether/Steve']").keySet());
    }

    @Test
    void iconsGoFromTheWarpToTheCategoryToTheKind() throws ConfigurateException {
        Assertions.assertEquals("sponsored-warp", show().get("2").icon());
        Assertions.assertEquals("house", show("icons: {of-warps: {spawn: house}}").get("2").icon());
        Marker dot = show("icons: {of-categories: {Food: '#010203'}}", "size: 2", "farthest: 500").get("1");
        Assertions.assertEquals("dot", dot.icon());
        Assertions.assertEquals(0x010203, dot.colour());
        Assertions.assertEquals(2, dot.size());
        Assertions.assertEquals(500, dot.farthest());
        Assertions.assertEquals("bread", show("icons: {of-categories: {food: '#010203'}, of-warps: {OldBakery: bread}}")
                .get("1").icon());
    }

    @Test
    void sponsoredWarpsComeBeforeThoseWithManyVisits() throws ConfigurateException {
        Map<String, Marker> shown = show("restricted: true");
        Assertions.assertTrue(shown.get("2").importance() > shown.get("1").importance());
        Assertions.assertTrue(shown.get("1").importance() > shown.get("3").importance());
    }

    /** Only then does a warp that nobody changed stay the same marker. */
    @Test
    void theSameWarpReadTwiceIsEqual() {
        Assertions.assertEquals(BAKERY, new Place(1, BAKERY.name(), BAKERY.command(), STEVE, "Steve", List.of(new Place.Category("food",
                "&aFood & drink")), BAKERY.description(), 10, 64, -20, 1234, 4.46, 12, BAKERY.stars(), 3, 1250, 86_400_000L, null, false, false, true));
    }

    @Test
    void anOldFileMeansTheSameAsTheOneOfThisVersion() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        ConfigurationNode old = YamlConfigurationLoader.builder().url(WarpMarkersTest.class.getResource("/config-0.1.4.yml")).build().load();
        Assertions.assertEquals(settings(problems), WarpSettings.read(old, problems::add));
        Assertions.assertEquals(settings(problems), WarpSettings.read(BasicConfigurationNode.root(), problems::add));
        Assertions.assertEquals(List.of(), problems);
    }
}
