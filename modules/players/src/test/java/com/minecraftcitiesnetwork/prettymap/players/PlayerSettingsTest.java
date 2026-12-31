package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class PlayerSettingsTest {

    private static final List<String> WORLD = List.of("world", "minecraft:overworld");
    private final List<String> problems = new ArrayList<>();

    private PlayerSettings settings(String... lines) throws ConfigurateException {
        return PlayerSettings.read(YamlConfigurationLoader.builder().buildAndLoadString(String.join("\n", lines)), this.problems::add);
    }

    private PlayerSettings file(String name) throws ConfigurateException {
        return PlayerSettings.read(YamlConfigurationLoader.builder().url(Objects.requireNonNull(
                PlayerSettingsTest.class.getResource(name))).build().load(), this.problems::add);
    }

    @Test
    void anOldFileMeansTheSameAsTheOneOfThisVersion() throws ConfigurateException {
        PlayerSettings usual = new PlayerSettings(true, SkinWebsites.USUAL.skins(), Share.FULL, Share.FULL, Set.of(), false, true, false, true, 1);
        Assertions.assertEquals(usual, file("/config.yml"));
        Assertions.assertEquals(usual, file("/config-0.1.4.yml"));
        Assertions.assertEquals(usual, settings(""));
        Assertions.assertEquals("", usual.look());
        Assertions.assertEquals(List.of(), this.problems);
    }

    @Test
    void mountsShowUnlessTheOwnerSaysOtherwise() throws ConfigurateException {
        Assertions.assertTrue(settings("people: true").hasMounts());
        Assertions.assertFalse(settings("mounts: false").hasMounts());
    }

    @Test
    void whoeverMeantToShowLessNeverShowsEverything() throws ConfigurateException {
        PlayerSettings wrong = settings("at-first: hiden", "at-most: hidden", "hide: [sneeking]", "every: 99");
        Assertions.assertEquals(Share.PIN, wrong.atFirst());
        Assertions.assertEquals(Share.PIN, wrong.atMost());
        Assertions.assertEquals(10, wrong.every());
        Assertions.assertEquals(3, this.problems.size());
    }

    @Test
    void whoIsAskedForSkinsIsUpToTheOwner() throws ConfigurateException {
        Assertions.assertEquals("", settings("skins-from: none").skinsFrom());
        Assertions.assertEquals("https://example.org/{skin}.png", settings("skins-from: 'https://example.org/{skin}.png'").skinsFrom());
        Assertions.assertEquals(List.of(), this.problems);
        Assertions.assertEquals(SkinWebsites.USUAL.skins(), settings("skins-from: 'https://example.org/'").skinsFrom());
        Assertions.assertEquals(1, this.problems.size());
    }

    @Test
    void theChoiceOfAPlayerCountsUpToTheMost() {
        Assertions.assertEquals(Share.HIDDEN, Share.of(null, Share.HIDDEN, Share.FULL));
        Assertions.assertEquals(Share.FULL, Share.of(Share.FULL, Share.HIDDEN, Share.FULL));
        Assertions.assertEquals(Share.PIN, Share.of(Share.FULL, Share.HIDDEN, Share.PIN));
        Assertions.assertEquals(Share.HIDDEN, Share.of(Share.HIDDEN, Share.FULL, Share.PIN));
    }

    @Test
    void worldsAndStatesCanBeLeftOut() throws ConfigurateException {
        PlayerSettings some = settings("hide: ['World:Minecraft:overworld']");
        Assertions.assertEquals("world", some.whyHidden(WORLD, "survival", false, () -> false));
        Assertions.assertNull(some.whyHidden(List.of("farm"), "survival", true, () -> true));
        PlayerSettings states = settings("hide: [Creative, sneaking, underground]");
        Assertions.assertEquals("game-mode", states.whyHidden(WORLD, "creative", false, () -> false));
        Assertions.assertEquals("sneaking", states.whyHidden(WORLD, "survival", true, () -> false));
        Assertions.assertEquals("underground", states.whyHidden(WORLD, "survival", false, () -> true));
        Assertions.assertNull(states.whyHidden(WORLD, "survival", false, () -> false));
        settings("").whyHidden(WORLD, "survival", true, () -> Assertions.fail("nobody asked for that"));
        Assertions.assertEquals(List.of(), this.problems);
    }

    @Test
    void pagesHearOnlyWhatIsOtherThanUsual() throws ConfigurateException {
        Assertions.assertEquals("{\"people\":false,\"names\":\"always\",\"every\":5}",
                settings("people: false", "names: always", "every: 5", "at-most: pin").look());
    }

    @Test
    void invisiblePlayersShowOnlyWhenTheOwnerClearlyWantsThat() throws ConfigurateException {
        Assertions.assertTrue(settings("invisible: true").showsInvisible());
        Assertions.assertFalse(settings("invisible: false").showsInvisible());
        Assertions.assertFalse(settings("invisible: maybe").showsInvisible());
    }

    @Test
    void theCommandAnswersWithTheRightText() {
        Assertions.assertEquals("shown", PlayersModule.answer(Share.FULL, Share.FULL));
        Assertions.assertEquals("only-pin", PlayersModule.answer(Share.PIN, Share.PIN));
        Assertions.assertEquals("all-pins", PlayersModule.answer(Share.FULL, Share.PIN));
    }

    /** The names are put together, so a missing one would only show in the game. */
    @Test
    void allTextsAreThere() {
        Messages english = Messages.english();
        for (String name : List.of("shown", "only-pin", "all-pins", "hidden", "not-shown", "why-spectator", "why-invisible", "why-permission",
                "why-world", "why-game-mode", "why-sneaking", "why-underground")) {
            Assertions.assertFalse(english.of("game." + name).isBlank());
        }
    }
}
