package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class BorderSettingsTest {

    private static BorderSettings read(String text) throws ConfigurateException {
        return BorderSettings.read(YamlConfigurationLoader.builder().buildAndLoadString(text));
    }

    @Test
    void theMapEndsAtTheBorderUnlessAskedOtherwise() throws ConfigurateException {
        for (String name : List.of("/config.yml", "/config-0.1.4.yml")) {
            ConfigurationNode file = YamlConfigurationLoader.builder().url(BorderSettingsTest.class.getResource(name)).build().load();
            Assertions.assertEquals(new BorderSettings(false, Set.of()), BorderSettings.read(file));
        }
        Assertions.assertEquals(new BorderSettings(false, Set.of()), read(""));
        Assertions.assertTrue(read("show-beyond: true").showsBeyond(List.of("world")));
    }

    @Test
    void itCanGoOnInSomeWorlds() throws ConfigurateException {
        for (String text : List.of("show-beyond: [Farm, 'minecraft:the_nether']", "show-beyond: farm")) {
            Assertions.assertTrue(read(text).showsBeyond(List.of("farm", "minecraft:farm")), text);
            Assertions.assertFalse(read(text).showsBeyond(List.of("world", "minecraft:overworld")), text);
        }
        Assertions.assertTrue(read("show-beyond: ['minecraft:the_nether']").showsBeyond(List.of("world_nether", "minecraft:the_nether")));
    }
}
