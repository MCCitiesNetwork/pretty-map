package com.minecraftcitiesnetwork.prettymap.nexo;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class FurnitureSettingsTest {

    /** @param lines what stands in the file of the module */
    private static FurnitureSettings settings(String... lines) throws ConfigurateException {
        ConfigurationNode file = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return FurnitureSettings.read(file, problem -> Assertions.fail(problem));
    }

    private static FurnitureSettings file(String name) throws ConfigurateException {
        return FurnitureSettings.read(YamlConfigurationLoader.builder().url(FurnitureSettingsTest.class.getResource(name)).build().load(),
                problem -> Assertions.fail(problem));
    }

    @Test
    void allFurnitureIsThereUnlessSomethingIsLeftOut() throws ConfigurateException {
        Assertions.assertEquals(file("/config.yml"), settings());
        Assertions.assertTrue(settings().showsIn(List.of("world")) && settings().showsKind("chair"));
        Assertions.assertFalse(settings("furniture: false").showsIn(List.of("world")));
        FurnitureSettings some = settings("hide: [Chair, 'world:world_nether']");
        Assertions.assertFalse(some.showsKind("chair") || some.showsIn(List.of("world_nether")));
        Assertions.assertTrue(some.showsKind("table") && some.showsIn(List.of("world")));
    }
}
