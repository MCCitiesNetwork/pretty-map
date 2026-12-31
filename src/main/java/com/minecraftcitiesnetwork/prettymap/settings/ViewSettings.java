package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * The part of page.yml about how the map moves, and how large and fine things are on it.
 *
 * @param steepest         how far anybody can tilt the map, in degrees
 * @param cameraUnderRoofs whether the camera goes under roofs, for whoever has not chosen
 * @param wheelSpeed       of a mouse, in percent of the usual. The sizes are in percent as well
 * @param detail           usual or low
 */
@ConfigSerializable
public record ViewSettings(
        @Setting("steepest") int steepest,
        @Setting("camera-under-roofs") boolean cameraUnderRoofs,
        @Setting("wheel-speed") int wheelSpeed,
        @Setting("icon-size") int iconSize,
        @Setting("name-size") int nameSize,
        @Setting("detail") @Nullable String detail
) {

    static final int USUAL_STEEPEST = 86;
    static final String USUAL_DETAIL = "usual";
    private static final List<String> DETAILS = List.of(USUAL_DETAIL, "low");

    public ViewSettings {
        steepest = Written.number(steepest, 30, USUAL_STEEPEST, USUAL_STEEPEST);
        wheelSpeed = Written.number(wheelSpeed, 50, 200, 100);
        iconSize = size(iconSize);
        nameSize = size(nameSize);
        detail = Written.oneOf(DETAILS, detail);
    }

    /** Larger ones would fill the one picture that holds all of them. */
    private static int size(int written) {
        return Written.number(written, 75, 150, 100);
    }
}
