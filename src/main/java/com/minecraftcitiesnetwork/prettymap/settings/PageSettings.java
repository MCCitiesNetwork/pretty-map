package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in page.yml: how the page looks and what it does. */
@ConfigSerializable
public record PageSettings(
        @Setting("title") @Required @NotNull String title,
        @Setting("only-flat") boolean onlyFlat,
        @Setting("time-of-day") @Nullable String timeOfDay,
        @Setting("icon-names") @Nullable String iconNames,
        @Setting("icon-names-side") @Nullable String iconNamesSide,
        @Setting("copy-coordinates-as") @Nullable String copyCoordinatesAs
) {

    private static final List<String> TIMES = List.of("day", "night", "world");
    private static final List<String> SIDES = List.of("above", "below", "left", "right");
    private static final String X_AND_Z = "{x} ~ {z}";

    public PageSettings {
        timeOfDay = oneOf(TIMES, timeOfDay);
        iconNames = word(iconNames).equals("always") ? "always" : "hover";
        iconNamesSide = oneOf(SIDES, iconNamesSide);
        // Without both numbers it would not tell a place
        copyCoordinatesAs = copyCoordinatesAs != null && copyCoordinatesAs.contains("{x}") && copyCoordinatesAs.contains("{z}")
                ? copyCoordinatesAs : X_AND_Z;
    }

    /** The first one for whatever is none of them. */
    private static @NotNull String oneOf(@NotNull List<String> words, @Nullable String written) {
        return words.contains(word(written)) ? word(written) : words.getFirst();
    }

    private static @NotNull String word(@Nullable String written) {
        return written == null ? "" : written.strip().toLowerCase(Locale.ROOT);
    }
}
