package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** Finds settings that came with a newer version and are not in the owner's file yet. */
final class ConfigKeyGaps {

    private ConfigKeyGaps() {
    }

    static @NotNull List<String> missingKeys(@NotNull ConfigurationNode bundled, @NotNull ConfigurationNode operator) {
        List<String> missing = new ArrayList<>();
        collect(bundled, operator, missing);
        missing.sort(null);
        return missing;
    }

    private static void collect(@NotNull ConfigurationNode bundled, @NotNull ConfigurationNode operator,
                                @NotNull List<String> missing) {
        if (!bundled.isMap()) {
            if (operator.virtual()) {
                missing.add(Arrays.stream(bundled.path().array()).map(String::valueOf)
                        .collect(Collectors.joining(".")));
            }
            return;
        }
        for (ConfigurationNode child : bundled.childrenMap().values()) {
            collect(child, operator.node(child.key()), missing);
        }
    }
}
