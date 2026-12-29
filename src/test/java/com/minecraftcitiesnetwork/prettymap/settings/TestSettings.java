package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** Settings as they come with the plugin, with a few others, for tests that need a map. */
public final class TestSettings {

    private TestSettings() {
    }

    /** @param others values by the names of their settings, of whichever file */
    public static @NotNull PrettyMapSettings with(@NotNull List<WorldSettings> worlds, @NotNull Map<String, Object> others) throws IOException {
        return new PrettyMapSettings(worlds, read(SettingsLoader.PAGE, PageSettings.class, others),
                read(SettingsLoader.WEB, WebSettings.class, others), read(SettingsLoader.SERVER, ServerSettings.class, others));
    }

    private static <T> @NotNull T read(@NotNull String name, @NotNull Class<T> type, @NotNull Map<String, Object> others) throws IOException {
        ConfigurationNode node = SettingsFile.of(new PluginFolder(Path.of("nowhere")), name, Logger.getAnonymousLogger()).bundledNode();
        for (Map.Entry<String, Object> other : others.entrySet()) {
            if (!node.node(other.getKey()).virtual()) {
                node.node(other.getKey()).set(other.getValue());
            }
        }
        T settings = node.get(type);
        if (settings == null) {
            throw new IOException(name + " is empty");
        }
        return settings;
    }
}
