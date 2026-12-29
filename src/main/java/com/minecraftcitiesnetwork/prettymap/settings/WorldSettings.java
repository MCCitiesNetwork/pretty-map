package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * A world on the map, and the piece of it that is shown.
 *
 * @param radiusZ how far the piece reaches north and south when it has corners, or 0 when it is round
 * @param kind    land, roofed or floating. Null for what the server says it is
 * @param roof    where the roof of a roofed world is cut off
 * @param caves   how many blocks daylight goes into caves
 * @param globe   how the world lies on a ball when it is seen from far away: part or whole. Null while it stays flat
 * @param look    colours and limits, which stand side by side with all else
 */
@ConfigSerializable
public record WorldSettings(
        @Setting("world") @Required @NotNull String world,
        @Setting("title") @Nullable String title,
        @Setting("middle-x") int middleX,
        @Setting("middle-z") int middleZ,
        @Setting("radius") int radius,
        @Setting("radius-z") int radiusZ,
        @Setting("kind") @Nullable String kind,
        @Setting("roof") @Nullable Integer roof,
        @Setting("caves-deep") @Nullable Integer caves,
        @Setting("globe") @Nullable String globe,
        @Setting("start") @Nullable StartSettings start,
        @Setting(nodeFromParent = true) @Nullable WorldLook look
) {

    public static final int DEFAULT_RADIUS = 3000;
    public static final int LARGEST_RADIUS = 40_000;
    private static final Set<String> KINDS = Set.of("land", "roofed", "floating");
    private static final Set<String> GLOBES = Set.of("part", "whole");

    public WorldSettings {
        title = title == null ? world : title;
        start = start == null ? StartSettings.WHOLE_WORLD : start;
        look = look == null ? WorldLook.USUAL : look;
        // A number that is missing arrives as 0
        radius = radius <= 0 ? DEFAULT_RADIUS : Math.min(LARGEST_RADIUS, radius);
        radiusZ = Math.clamp(radiusZ, 0, LARGEST_RADIUS);
        kind = kind == null ? "" : kind.strip().toLowerCase(Locale.ROOT);
        kind = KINDS.contains(kind) ? kind : null;
        globe = globe == null ? "" : globe.strip().toLowerCase(Locale.ROOT);
        globe = GLOBES.contains(globe) ? globe : null;
    }

    /** A world that looks as usual. */
    public WorldSettings(@NotNull String world, @Nullable String title, int middleX, int middleZ, int radius, int radiusZ,
                         @Nullable String globe, @Nullable StartSettings start) {
        this(world, title, middleX, middleZ, radius, radiusZ, null, null, null, globe, start, null);
    }
}
