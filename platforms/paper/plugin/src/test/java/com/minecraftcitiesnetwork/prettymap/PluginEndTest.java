package com.minecraftcitiesnetwork.prettymap;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PluginEndTest {

    /** Paper keeps the object of the plugin, and a module that is still at work would go on without a map. */
    @Test
    void allWorkOfModulesEndsWithThePlugin() {
        PluginStandIn server = new PluginStandIn(List.of());
        int[] steps = {0};
        server.plugin().smallSteps().begin(() -> ++steps[0] > 0);
        server.tick();
        int before = steps[0];
        Assertions.assertTrue(before > 0);
        server.plugin().onDisable();
        server.tick(5);
        server.plugin().smallSteps().begin(() -> ++steps[0] > 0);
        server.tick(5);
        Assertions.assertEquals(before, steps[0]);
    }
}
