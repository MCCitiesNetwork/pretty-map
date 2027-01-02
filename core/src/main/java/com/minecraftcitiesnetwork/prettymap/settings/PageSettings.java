package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * What stands in page.yml: how the page looks and what it does. Its groups stand in the file side by side with all else.
 *
 * @param layers what the owner wants of layers, by their ids. Those of the page itself begin with a colon
 */
@ConfigSerializable
public record PageSettings(
        @Setting("title") @Required @NotNull String title,
        @Setting(nodeFromParent = true) @NotNull LookSettings look,
        @Setting("layers") @Nullable Map<String, LayerSettings> layers,
        @Setting("only-flat") boolean onlyFlat,
        @Setting("time-of-day") @Nullable String timeOfDay,
        @Setting("icon-names") @Nullable String iconNames,
        @Setting("icon-names-side") @Nullable String iconNamesSide,
        @Setting("copy-coordinates-as") @Nullable String copyCoordinatesAs,
        @Setting("copy-heights-as") @Nullable String copyHeightsAs,
        @Setting(nodeFromParent = true) @NotNull ReliefSettings relief,
        @Setting(nodeFromParent = true) @NotNull ViewSettings view
) {

    private static final List<String> TIMES = List.of("day", "night", "world");
    private static final List<String> SIDES = List.of("above", "below", "left", "right");
    private static final String X_AND_Z = "{x} ~ {z}";
    static final String X_Y_Z = "{x} {y} {z}";

    public PageSettings {
        layers = layers == null ? Map.of() : layers.entrySet().stream().filter(layer -> layer.getValue() != null
                && !layer.getValue().equals(LayerSettings.NONE)).collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        timeOfDay = Written.oneOf(TIMES, timeOfDay);
        iconNames = Written.word(iconNames).equals("always") ? "always" : "hover";
        iconNamesSide = Written.oneOf(SIDES, iconNamesSide);
        // Without all numbers it would not tell a place
        copyCoordinatesAs = hasAll(copyCoordinatesAs, "{x}", "{z}") ? copyCoordinatesAs : X_AND_Z;
        copyHeightsAs = hasAll(copyHeightsAs, "{x}", "{y}", "{z}") ? copyHeightsAs : X_Y_Z;
    }

    private static boolean hasAll(@Nullable String text, @NotNull String... numbers) {
        return text != null && List.of(numbers).stream().allMatch(text::contains);
    }
}
