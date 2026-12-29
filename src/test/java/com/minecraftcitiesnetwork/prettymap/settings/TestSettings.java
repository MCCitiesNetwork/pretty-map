package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** Settings as they come with the plugin, with a few others, for tests that need a map. */
public final class TestSettings {

    private TestSettings() {
    }

    /** @param others values by the names of their settings, of whichever file */
    public static @NotNull PrettyMapSettings with(@NotNull List<WorldSettings> worlds, @NotNull Map<String, Object> others) throws IOException {
        return new PrettyMapSettings(worlds, read(SettingsLoader.PAGE, PageSettings.class, others),
                read(SettingsLoader.WEB, WebSettings.class, others), read(SettingsLoader.SERVER, ServerSettings.class, others));
    }

    /** Also one that does not stand in the file that comes with the plugin, as it is rare. */
    private static boolean hasSetting(@NotNull Class<?> type, @NotNull String name) {
        // The annotation of a component goes to its field, too
        return Arrays.stream(type.getDeclaredFields()).map(field -> field.getAnnotation(Setting.class))
                .anyMatch(setting -> setting != null && setting.value().equals(name));
    }

    private static <T> @NotNull T read(@NotNull String name, @NotNull Class<T> type, @NotNull Map<String, Object> others) throws IOException {
        ConfigurationNode node = SettingsFile.of(new PluginFolder(Path.of("nowhere")), name, Logger.getAnonymousLogger()).bundledNode();
        for (Map.Entry<String, Object> other : others.entrySet()) {
            if (hasSetting(type, other.getKey())) {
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
