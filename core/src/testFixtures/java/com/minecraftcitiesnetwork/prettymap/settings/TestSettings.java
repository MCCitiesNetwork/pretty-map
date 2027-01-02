package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;

/** Settings as they come with the plugin, with a few others, for tests that need a map. */
public final class TestSettings {

    private TestSettings() {
    }

    /** @param others values by the names of their settings, of whichever file */
    public static @NotNull PrettyMapSettings with(@NotNull List<WorldSettings> worlds, @NotNull Map<String, Object> others) throws IOException {
        return new PrettyMapSettings(worlds, read(SettingsLoader.PAGE, PageSettings.class, others),
                read(SettingsLoader.WEB, WebSettings.class, others), read(SettingsLoader.SERVER, ServerSettings.class, others),
                messages(others), SettingsLoader.harmless(String.valueOf(others.getOrDefault("style.css", ""))));
    }

    /** A world that looks as usual but for these values, by the names of their settings. */
    public static @NotNull WorldSettings world(@NotNull Map<String, Object> values) throws IOException {
        return Objects.requireNonNull(BasicConfigurationNode.root().set(values).get(WorldSettings.class));
    }

    private static @NotNull Messages messages(@NotNull Map<String, Object> others) throws IOException {
        ConfigurationNode english = SettingsFile.of(new PluginFolder(Path.of("nowhere")), SettingsLoader.MESSAGES, Logger.getAnonymousLogger()).bundledNode();
        return Messages.of(BasicConfigurationNode.root().set(others.getOrDefault("messages", Map.of())), english);
    }

    private static <T> @NotNull T read(@NotNull String name, @NotNull Class<T> type, @NotNull Map<String, Object> others) throws IOException {
        ConfigurationNode node = SettingsFile.of(new PluginFolder(Path.of("nowhere")), name, Logger.getAnonymousLogger()).bundledNode();
        for (Map.Entry<String, Object> other : others.entrySet()) {
            // Each file only takes what it knows
            node.node(other.getKey()).set(other.getValue());
        }
        T settings = node.get(type);
        if (settings == null) {
            throw new IOException(name + " is empty");
        }
        return settings;
    }
}
