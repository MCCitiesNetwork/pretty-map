package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ClaimMarkersTest {

    private static final UUID STEVE = new UUID(1, 2);
    private static final UUID ALEX = new UUID(3, 4);
    private static final Trust TRUST = new Trust(List.of(), List.of(ALEX.toString(), "public"), List.of("[vip.*]"), List.of());
    private static final Land OF_STEVE = land("7", STEVE, false, false);
    private static final Land PART = land("9", STEVE, true, true);
    private static final Land OF_NOBODY = land("8", null, false, false);

    private static Land land(String id, UUID owner, boolean isPart, boolean hasHeights) {
        return new Land(id, id, owner, isPart, isPart ? 0 : 2, Outline.ofBox(-10, 20, -1, 24), 40, 60, hasHeights, TRUST);
    }

    /** The settings that come with the module, with these lines in place of theirs. */
    private static ClaimSettings settings(List<String> problems, String... lines) throws ConfigurateException {
        ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(ClaimMarkersTest.class.getResourceAsStream("/config.yml")),
                StandardCharsets.UTF_8))).build().load();
        ConfigurationNode own = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return ClaimSettings.read(own.mergeFrom(bundled), problems::add);
    }

    private static Map<String, Marker> show(String... lines) throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        Names names = new Names(Map.of(STEVE, "Steve", ALEX, "A*lex")::get);
        Map<String, Marker> shown = new ClaimMarkers(settings(problems, lines), names, Messages.english())
                .of(List.of("world", "minecraft:overworld"), List.of(OF_STEVE, OF_NOBODY, PART));
        Assertions.assertEquals(List.of(), problems);
        return shown;
    }

    @Test
    void nothingTellsWhoseAClaimIsUnlessAskedFor() throws ConfigurateException {
        Marker claim = show("colours: {one-for-each-owner: true}").get("7");
        Assertions.assertEquals("", claim.label(), "The search would find thousands of them");
        Assertions.assertEquals("**Size:** 10 x 5 blocks\n**Area:** 50 blocks\n**Subdivisions:** 2", claim.detail());
        Assertions.assertEquals(0xFAB005, claim.colour());
        Assertions.assertFalse(claim.toString().contains("Steve") || claim.toString().contains(STEVE.toString()));
    }

    @Test
    void onlyClaimsThatChangedAreMadeAnew() throws ConfigurateException {
        Names names = new Names(Map.of(STEVE, "Steve", ALEX, "Alex")::get);
        ClaimMarkers markers = new ClaimMarkers(settings(new ArrayList<>(), "owners: true"), names, Messages.english());
        Marker before = markers.of(List.of("world"), List.of(OF_STEVE)).get("7");
        Assertions.assertSame(before, markers.of(List.of("world"), List.of(land("7", STEVE, false, false))).get("7"));
        Assertions.assertTrue(markers.of(List.of("world"), List.of(land("7", ALEX, false, false))).get("7").label().contains("Alex"));
    }

    @Test
    void claimsHideFromAfarOnlyWhenTheOwnerSwitchesThatOn() throws ConfigurateException {
        double withoutLimit = Marker.point(0, 0, 0).build().farthest();
        Assertions.assertEquals(withoutLimit, show().get("7").farthest());
        Assertions.assertEquals(withoutLimit, show("farthest: 600").get("7").farthest());
        Assertions.assertEquals(2500, show("hide-from-afar: true").get("7").farthest());
        Assertions.assertEquals(600, show("hide-from-afar: true", "farthest: 600").get("7").farthest());
    }

    @Test
    void ownersAndTrustedAreNamedWhenAskedFor() throws ConfigurateException {
        Marker claim = show("owners: true", "trusted: true").get("7");
        Assertions.assertEquals("Claim of Steve, 10 x 5 blocks", claim.label());
        Assertions.assertEquals("**Area:** 50 blocks\n**Subdivisions:** 2\n**May build:** " + Marker.plain("A*lex, everybody")
                + "\n**May open containers:** " + Marker.plain("[vip.*]"), claim.detail());
        Assertions.assertEquals("Part of a claim of Steve, 10 x 5 blocks", show("owners: true").get("9").label());
    }

    @Test
    void aClaimWithoutTrustedSaysSoAndAShapeSaysHowFarItGoes() throws ConfigurateException {
        List<int[]> bent = List.of(new int[] {0, 0}, new int[] {99, 0}, new int[] {99, 4}, new int[] {4, 4},
                new int[] {4, 49}, new int[] {0, 49});
        Land claim = new Land("7", "7", STEVE, false, 0, Outline.ofBlocks(bent), 40, 60, false, Trust.NOBODY);
        Marker marker = new ClaimMarkers(settings(new ArrayList<>(), "owners: true", "trusted: true"),
                new Names(id -> "Steve"), Messages.english()).of(List.of("world"), List.of(claim)).get("7");
        Assertions.assertEquals("Claim of Steve, up to 100 x 50 blocks", marker.label());
        Assertions.assertEquals("**Area:** 725 blocks\n**Trusted:** nobody", marker.detail());
    }

    @Test
    void aLongListOfNamesIsCut() throws ConfigurateException {
        Trust many = new Trust(List.of(), IntStream.range(0, 32).mapToObj(i -> "name" + i).toList(), List.of(), List.of());
        Land claim = new Land("7", "7", STEVE, false, 0, Outline.ofBox(0, 0, 9, 9), 40, 60, false, many);
        Marker marker = new ClaimMarkers(settings(new ArrayList<>(), "trusted: true"), new Names(id -> null), Messages.english())
                .of(List.of("world"), List.of(claim)).get("7");
        Assertions.assertTrue(marker.detail().endsWith(" and 12 more"), marker.detail());
    }

    @Test
    void ownTextsAreFilledIn() throws ConfigurateException {
        Marker claim = show("texts: {claim: 'No. {id} in {world}', details: ['{area} blocks', 'of {owner}']}").get("7");
        Assertions.assertEquals("No. 7 in world", claim.label());
        Assertions.assertEquals("50 blocks", claim.detail());
    }

    @Test
    void administrativeClaimsCanBeLeftOut() throws ConfigurateException {
        Assertions.assertEquals("Administrative claim, 10 x 5 blocks", show().get("8").label());
        Assertions.assertEquals(Set.of("7", "9"), show("admin-claims: false").keySet());
    }

    @Test
    void playersAndWorldsCanBeLeftOut() throws ConfigurateException {
        Assertions.assertEquals(Set.of("8"), show("hide: [sTEVE]").keySet());
        Assertions.assertEquals(Set.of("8"), show("hide: ['" + STEVE + "']").keySet());
        Assertions.assertEquals(Set.of("8"), show("hide: ['minecraft:overworld/Steve']").keySet());
        Assertions.assertEquals(Set.of("8"), show("only: [administrator]").keySet());
        Assertions.assertEquals(Set.of(), show("hide: ['world:World']").keySet());
        Assertions.assertEquals(Set.of(), show("only: ['world:world_nether', 'world_nether/Steve']").keySet());
        Assertions.assertEquals(Set.of("7", "8", "9"), show("only: ['world:world']", "hide: [Alex]").keySet());
    }

    @Test
    void coloursGoFromTheClaimToTheOwnerToTheKind() throws ConfigurateException {
        Assertions.assertEquals(0x9C36B5, show().get("8").colour());
        Assertions.assertEquals(0xF1F3F5, show().get("9").colour());
        Assertions.assertEquals(0x010203, show("colours: {of-owners: {Steve: '#010203'}}").get("7").colour());
        Marker claim = show("colours: {of-owners: {Steve: '#010203'}, of-claims: {7: '#040506'}}", "width: 5", "opacity: 0.5")
                .get("7");
        Assertions.assertEquals(0x040506, claim.colour());
        Assertions.assertEquals(0x040506, claim.fill());
        Assertions.assertEquals(5, claim.width());
        Assertions.assertEquals(.5, claim.fillOpacity());
        Assertions.assertNotEquals(0xFAB005, show("owners: true", "colours: {one-for-each-owner: true}").get("7").colour());
    }

    @Test
    void onlyWallsAndPartsWithHeightsAreNotFlat() throws ConfigurateException {
        Assertions.assertInstanceOf(Shape.Ground.class, show().get("7").shape());
        Assertions.assertInstanceOf(Shape.Area.class, show().get("9").shape());
        Assertions.assertInstanceOf(Shape.Area.class, show("walls: true").get("7").shape());
    }

    @Test
    void whatMakesNoSenseIsToldAndLeftOut() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        ClaimSettings settings = settings(problems, "colours: {claims: gold, of-owners: {Steve: 5}}", "read-again-after: -3");
        Assertions.assertEquals(2, problems.size());
        Assertions.assertEquals(0xFAB005, settings.colours().claims());
        Assertions.assertEquals(Map.of(), settings.colours().ofOwners());
        Assertions.assertEquals(1, settings.secondsBetweenAll());
    }

    @Test
    void anOldFileMeansTheSameAsTheOneOfThisVersion() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        ConfigurationNode old = YamlConfigurationLoader.builder().url(ClaimMarkersTest.class.getResource("/config-0.1.4.yml")).build().load();
        Assertions.assertEquals(settings(problems), ClaimSettings.read(old, problems::add));
        Assertions.assertEquals(settings(problems), ClaimSettings.read(BasicConfigurationNode.root(), problems::add));
        Assertions.assertEquals(List.of(), problems);
    }

    @Test
    void eachNameIsLookedUpOnceEvenWhenNobodyKnowsIt() throws ConfigurateException {
        AtomicInteger asked = new AtomicInteger();
        ClaimMarkers markers = new ClaimMarkers(settings(new ArrayList<>(), "owners: true"), new Names(id -> {
            asked.incrementAndGet();
            return null;
        }), Messages.english());
        markers.of(List.of("world"), List.of(OF_STEVE));
        Assertions.assertEquals("", markers.of(List.of("world"), List.of(OF_STEVE)).get("7").label());
        Assertions.assertEquals(1, asked.get());
    }
}
