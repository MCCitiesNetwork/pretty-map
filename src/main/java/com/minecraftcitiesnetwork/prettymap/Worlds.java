package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.Sight;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out what the map has to know about the server's worlds. Main thread only. */
final class Worlds {

    /**
     * Without a border of its own a world has one 30 million blocks away. Nobody wants to draw all of that, and a world that was made larger than this is for its owner to
     * say, as drawing it can take days and a large part of the disk. This limits only what a new map begins with, and not what the settings say.
     */
    private static final int FARTHEST_BORDER = 40_000;

    /** Roughly the bytes that the map needs for each patch of its area once there is land everywhere. With a third of it land it is about half of that. */
    private static final int BYTES_OF_PATCH = 1000;

    private Worlds() {
    }

    /** By its name, as {@code world_nether}, or by its key, as {@code minecraft:the_nether}. */
    static @Nullable World find(@NotNull Server server, @NotNull String name) {
        World world = server.getWorld(name);
        NamespacedKey key = world == null ? NamespacedKey.fromString(name) : null;
        return key == null ? world : server.getWorld(key);
    }

    /** What to tell the owner when the area is so large that the server would run out of memory, as with the 30 million blocks of a border that nobody set, or null. */
    static @Nullable String tooLarge(@NotNull WorldSettings settings, long memory) {
        double wide = 2.0 * settings.radius();
        double blocks = settings.radiusZ() == 0 ? Math.PI / 4 * wide * wide : wide * 2 * settings.radiusZ();
        double needed = blocks / (Patch.SIZE * Patch.SIZE) * BYTES_OF_PATCH;
        return needed < memory / 2.0 ? null : String.format(Locale.ROOT, "The map cannot reach %,d blocks from the middle of %s. It would need about %,.0f GB of memory for that, and the server has %,.1f GB."
                + " Choose a smaller radius in worlds.yml, or give the server more memory.", settings.radius(), settings.title(), Math.ceil(needed / 1e9), memory / 1e9);
    }

    static @NotNull MapWorld describe(@NotNull World world, @NotNull WorldSettings settings) {
        MapArea area = new MapArea(settings.middleX(), settings.middleZ(), settings.radius(), settings.radiusZ(),
                world.getSeaLevel());
        return new MapWorld(idOf(world), world.getWorldPath().resolve("region"), area, sight(world, settings));
    }

    /**
     * What a new map of a world begins with.
     *
     * @param border how far away the border is when that is too far to follow it, or 0
     */
    record FirstArea(int middleX, int middleZ, int radius, long border) {

        /** What the owner should know when the map could not tell how much they want, or null. */
        @Nullable String describe(@NotNull String world) {
            return this.border == 0 ? null : String.format(Locale.ROOT, "The border of %s is %,d blocks from its middle, so the map did not take all of that. It begins with %,d blocks around the spawn"
                    + " at %d, %d. For more or less, change radius in worlds.yml and use /prettymap reload. It may be as large as you like.", world, this.border, this.radius, this.middleX, this.middleZ);
        }
    }

    /** As far as the border, or around the spawn when that is farther away than anybody builds. */
    static @NotNull FirstArea firstArea(@NotNull World world) {
        WorldBorder border = world.getWorldBorder();
        double radius = border.getSize() / 2;
        if (radius <= FARTHEST_BORDER) {
            return new FirstArea(border.getCenter().getBlockX(), border.getCenter().getBlockZ(), (int) Math.ceil(radius), 0);
        }
        Location spawn = world.getSpawnLocation();
        return new FirstArea(spawn.getBlockX(), spawn.getBlockZ(), WorldSettings.DEFAULT_RADIUS, (long) radius);
    }

    static @NotNull String idOf(@NotNull World world) {
        return MapWorld.idOf(world.getKey().getNamespace(), world.getKey().getKey());
    }

    private static @NotNull Sight sight(@NotNull World world, @NotNull WorldSettings settings) {
        WorldKind kind = settings.kind() == null ? kind(world) : WorldKind.valueOf(settings.kind().toUpperCase(Locale.ROOT));
        return new Sight(kind, settings.roof() == null ? Sight.ROOF : settings.roof(),
                settings.caves() == null ? Sight.DEEPEST : settings.caves());
    }

    private static @NotNull WorldKind kind(@NotNull World world) {
        if (world.hasCeiling()) {
            return WorldKind.ROOFED;
        }
        return world.getEnvironment() == World.Environment.THE_END ? WorldKind.FLOATING : WorldKind.LAND;
    }
}
