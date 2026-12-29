package com.minecraftcitiesnetwork.prettymap.players;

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
        PlayerSettings usual = new PlayerSettings(true, Share.FULL, Share.FULL, Set.of(), true, false, 1);
        Assertions.assertEquals(usual, file("/config.yml"));
        Assertions.assertEquals(usual, file("/config-0.1.4.yml"));
        Assertions.assertEquals(usual, settings(""));
        Assertions.assertEquals("", usual.look());
        Assertions.assertEquals(List.of(), this.problems);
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
    void theChoiceOfAPlayerCountsUpToTheMost() {
        Assertions.assertEquals(Share.HIDDEN, Share.of(null, Share.HIDDEN, Share.FULL));
        Assertions.assertEquals(Share.FULL, Share.of(Share.FULL, Share.HIDDEN, Share.FULL));
        Assertions.assertEquals(Share.PIN, Share.of(Share.FULL, Share.HIDDEN, Share.PIN));
        Assertions.assertEquals(Share.HIDDEN, Share.of(Share.HIDDEN, Share.FULL, Share.PIN));
    }

    @Test
    void worldsAndStatesCanBeLeftOut() throws ConfigurateException {
        PlayerSettings some = settings("hide: ['World:Minecraft:overworld']");
        Assertions.assertEquals("in this world", some.whyHidden(WORLD, "survival", false, () -> false));
        Assertions.assertNull(some.whyHidden(List.of("farm"), "survival", true, () -> true));
        PlayerSettings states = settings("hide: [Creative, sneaking, underground]");
        Assertions.assertEquals("in creative mode", states.whyHidden(WORLD, "creative", false, () -> false));
        Assertions.assertEquals("while you sneak", states.whyHidden(WORLD, "survival", true, () -> false));
        Assertions.assertEquals("while you are underground", states.whyHidden(WORLD, "survival", false, () -> true));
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
    void answersOfTheCommandAreTrue() {
        Assertions.assertTrue(PlayersModule.answer(Share.FULL, Share.FULL, null).startsWith("You are on the web map, also when you fly"));
        Assertions.assertTrue(PlayersModule.answer(Share.PIN, Share.PIN, null).startsWith("You are only a pin"));
        Assertions.assertTrue(PlayersModule.answer(Share.FULL, Share.PIN, null).contains("as a pin, as everybody on this server"));
        Assertions.assertEquals("Your choice is kept, but the web map does not show you in creative mode.",
                PlayersModule.answer(Share.FULL, Share.PIN, "in creative mode"));
    }
}
