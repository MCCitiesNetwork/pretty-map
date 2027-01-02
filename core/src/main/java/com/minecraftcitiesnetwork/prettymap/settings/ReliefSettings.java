package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * The part of page.yml about what is painted over the map: the night and heights.
 *
 * @param nightBrightness in percent of the usual
 * @param lampColour      as {@code #rrggbb}, or null for the usual one
 * @param contourStep     so many blocks of height lie between two lines
 * @param heightColours   from low to high, or empty for the usual ones
 * @param heightRange     so many blocks above the sea the last colour begins
 */
@ConfigSerializable
public record ReliefSettings(
        @Setting("night-brightness") int nightBrightness,
        @Setting("lamp-colour") @Nullable String lampColour,
        @Setting("contour-step") int contourStep,
        @Setting("height-colours") @Nullable List<String> heightColours,
        @Setting("height-range") int heightRange
) {

    static final int USUAL_STEP = 5;
    static final int USUAL_RANGE = 180;
    private static final int COLOURS = 5;

    public ReliefSettings {
        nightBrightness = Written.number(nightBrightness, 50, 200, 100);
        lampColour = Written.colour(lampColour);
        contourStep = Written.number(contourStep, 2, 64, USUAL_STEP);
        heightColours = heightColours == null ? List.of() : colours(heightColours);
        heightRange = Written.number(heightRange, 20, 380, USUAL_RANGE);
    }

    /** All of them, or none: with one missing nobody could tell heights apart. */
    private static @NotNull List<String> colours(@NotNull List<String> written) {
        List<String> read = written.stream().map(Written::colour).filter(Objects::nonNull).toList();
        return read.size() == COLOURS && written.size() == COLOURS ? read : List.of();
    }
}
