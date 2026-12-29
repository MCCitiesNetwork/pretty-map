package com.minecraftcitiesnetwork.prettymap.directions;

import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** What stands in the module's config.yml, by the kind of transport in small letters. Each has something for {@link #OTHER}. */
record StopSettings(@NotNull Map<String, String> icons, @NotNull Map<String, Double> sizes, @NotNull Map<String, Double> distances,
                    int secondsBetweenAll) {

    private static final String OTHER = "other";
    private static final Map<String, String> ICONS = Map.of("train", "train", "bus", "bus", OTHER, "dot");
    private static final Map<String, Double> SIZES = Map.of(OTHER, 1.0);
    private static final Map<String, Double> DISTANCES = Map.of("train", 8000.0, OTHER, 2000.0);
    private static final int LEAST_SECONDS = 10;

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull StopSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        Map<String, String> icons = new HashMap<>(ICONS);
        icons.putAll(SettingReader.names(file.node("icons")));
        return new StopSettings(Map.copyOf(icons), numbers(file.node("size"), SIZES, problems),
                numbers(file.node("farthest"), DISTANCES, problems), Math.max(LEAST_SECONDS, file.node("read-again-after").getInt(60)));
    }

    /** One number alone is meant for all kinds. */
    private static @NotNull Map<String, Double> numbers(@NotNull ConfigurationNode from, @NotNull Map<String, Double> usual,
                                                        @NotNull Consumer<String> problems) {
        if (!from.isMap()) {
            return from.raw() instanceof Number one ? Map.of(OTHER, one.doubleValue()) : usual;
        }
        Map<String, Double> numbers = new HashMap<>(usual);
        from.childrenMap().forEach((key, node) -> {
            if (node.raw() instanceof Number number) {
                numbers.put(String.valueOf(key).toLowerCase(Locale.ROOT), number.doubleValue());
            } else {
                problems.accept(from.key() + " of " + key + " has to be a number");
            }
        });
        return Map.copyOf(numbers);
    }

    @NotNull String icon(@NotNull String kind) {
        return this.icons.getOrDefault(kind, this.icons.get(OTHER));
    }

    double size(@NotNull String kind) {
        return this.sizes.getOrDefault(kind, this.sizes.get(OTHER));
    }

    double farthest(@NotNull String kind) {
        return this.distances.getOrDefault(kind, this.distances.get(OTHER));
    }
}
