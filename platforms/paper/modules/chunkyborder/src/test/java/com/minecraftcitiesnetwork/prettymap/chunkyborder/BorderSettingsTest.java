package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class BorderSettingsTest {

    private static BorderSettings read(String text) throws ConfigurateException {
        return BorderSettings.read(YamlConfigurationLoader.builder().buildAndLoadString(text));
    }

    @Test
    void theMapIsTrimmedAtTheBorderOnlyWhenAskedTo() throws ConfigurateException {
        Assertions.assertEquals(new BorderSettings(true, Set.of()), file("/config.yml"));
        Assertions.assertEquals(new BorderSettings(true, Set.of()), read(""));
        Assertions.assertFalse(read("show-beyond: false").showsBeyond(List.of("world")));
        // Whoever has a file from before keeps what it says
        Assertions.assertEquals(new BorderSettings(false, Set.of()), file("/config-0.1.4.yml"));
    }

    private static BorderSettings file(String name) throws ConfigurateException {
        return BorderSettings.read(YamlConfigurationLoader.builder().url(BorderSettingsTest.class.getResource(name)).build().load());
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
