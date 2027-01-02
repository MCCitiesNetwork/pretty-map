package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleManifest;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** A mistake in this file makes PrettyMap leave out the module with no more than a warning. */
class ManifestTest {

    @Test
    void prettyMapFindsTheModule() throws IOException {
        ModuleManifest manifest = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(ManifestTest.class.getResourceAsStream("/module-manifest.yml")),
                StandardCharsets.UTF_8))).build().load().get(ModuleManifest.class);
        Assertions.assertNotNull(manifest);
        Assertions.assertEquals("griefprevention", manifest.moduleName());
        Assertions.assertEquals(GriefPreventionModule.class.getName(), manifest.entryClass());
        Assertions.assertEquals(PrettyMapPlugin.class.getName(), manifest.expectedPluginClass());
        Assertions.assertTrue(manifest.reloadable(), "its settings follow /prettymap reload");
    }
}
