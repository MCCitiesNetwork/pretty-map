package com.minecraftcitiesnetwork.prettymap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class PluginDescriptorTest {

    private static @NotNull String descriptor() throws IOException {
        try (InputStream stream = PrettyMapPlugin.class.getResourceAsStream("/paper-plugin.yml")) {
            Assertions.assertNotNull(stream, "paper-plugin.yml is not on the classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void adminsMayDoAllThatOthersMay() throws IOException {
        ConfigurationNode permissions = YamlConfigurationLoader.builder().buildAndLoadString(descriptor()).node("permissions");
        Set<Object> others = new HashSet<>(permissions.childrenMap().keySet());
        others.remove("prettymap.admin");
        Assertions.assertEquals(Set.of("prettymap.use", "prettymap.here", "prettymap.moderate"), others);
        Assertions.assertEquals(others, permissions.node("prettymap.admin", "children").childrenMap().keySet());
        // The game reads them like this
        Map<String, Object> admin = Map.of("default", "op", "children", permissions.node("prettymap.admin", "children").raw());
        Permission read = Permission.loadPermission("prettymap.admin", admin);
        Assertions.assertEquals(Map.of("prettymap.use", true, "prettymap.here", true, "prettymap.moderate", true), read.getChildren());
        Assertions.assertEquals(PermissionDefault.OP, read.getDefault());
    }

    @Test
    void theDescriptorNamesTheMainClassAndHasItsVersionExpanded() throws IOException {
        String descriptor = descriptor();
        Assertions.assertTrue(descriptor.contains("main: " + PrettyMapPlugin.class.getName()));
        Assertions.assertFalse(descriptor.contains("${"), "the version placeholder was not expanded");
    }
}
