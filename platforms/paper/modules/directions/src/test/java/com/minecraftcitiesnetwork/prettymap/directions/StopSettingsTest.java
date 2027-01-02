package com.minecraftcitiesnetwork.prettymap.directions;

import java.io.BufferedReader;
import java.io.StringReader;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class StopSettingsTest {

    /** @param lines what stands in the file of the module */
    private static StopSettings settings(String... lines) throws ConfigurateException {
        ConfigurationNode file = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return StopSettings.read(file, problem -> Assertions.fail(problem));
    }

    private static StopSettings file(String name) throws ConfigurateException {
        return StopSettings.read(YamlConfigurationLoader.builder().url(StopSettingsTest.class.getResource(name)).build().load(),
                problem -> Assertions.fail(problem));
    }

    @Test
    void withoutAnythingInTheFileAllIsAsBefore() throws ConfigurateException {
        StopSettings usual = file("/config.yml");
        for (StopSettings settings : new StopSettings[] {usual, settings()}) {
            Assertions.assertEquals("train", settings.icon("train"));
            Assertions.assertEquals("bus", settings.icon("bus"));
            Assertions.assertEquals("dot", settings.icon("ferry"));
            Assertions.assertEquals(8000, settings.farthest("train"));
            Assertions.assertEquals(2000, settings.farthest("bus"));
            Assertions.assertEquals(1, settings.size("train"));
            Assertions.assertEquals(60, settings.secondsBetweenAll());
        }
    }

    @Test
    void eachKindCanBeOther() throws ConfigurateException {
        StopSettings settings = settings("icons: {Ferry: ship}", "size: 2", "farthest: {ferry: 500}", "read-again-after: 0");
        Assertions.assertEquals("ship", settings.icon("ferry"));
        Assertions.assertEquals("train", settings.icon("train"));
        Assertions.assertEquals(2, settings.size("train"));
        Assertions.assertEquals(500, settings.farthest("ferry"));
        Assertions.assertEquals(8000, settings.farthest("train"));
        Assertions.assertEquals(10, settings.secondsBetweenAll());
    }
}
