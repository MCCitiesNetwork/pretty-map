package com.minecraftcitiesnetwork.prettymap.settings;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * How a world looks, and from how near and far.
 *
 * @param sky        as {@code #rrggbb}, or null for the usual one of its kind
 * @param brightness in percent of the usual, and so is haze: how far away it begins
 * @param nearest    so many blocks fit across the shorter side of the window at least, as in {@link StartSettings}. 0 for the usual
 * @param farthest   the same for the most
 */
@ConfigSerializable
public record WorldLook(
        @Setting("sky") @Nullable String sky,
        @Setting("brightness") int brightness,
        @Setting("haze") int haze,
        @Setting("nearest") int nearest,
        @Setting("farthest") int farthest
) {

    public static final WorldLook USUAL = new WorldLook(null, 0, 0, 0, 0);
    /** With more than that people would not get close to anything. */
    private static final int LARGEST_NEAREST = 1000;

    public WorldLook {
        sky = Written.colour(sky);
        brightness = Written.number(brightness, 50, 150, 100);
        // Farther away the land would end before the haze hides it
        haze = Written.number(haze, 25, 170, 100);
        nearest = Math.clamp(nearest, 0, LARGEST_NEAREST);
        farthest = farthest <= 0 ? 0 : Math.max(nearest, farthest);
    }
}
