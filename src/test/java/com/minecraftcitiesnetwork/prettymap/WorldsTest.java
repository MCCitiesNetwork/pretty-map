package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import java.lang.reflect.Proxy;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WorldsTest {

    private static final Location SPAWN = new Location(null, 120.5, 70, -8.5);

    /** A world with a border of this size around 1000, -2000, which spawns players somewhere else. */
    private static @NotNull World world(double size) {
        WorldBorder border = (WorldBorder) Proxy.newProxyInstance(WorldsTest.class.getClassLoader(), new Class<?>[] {WorldBorder.class}, (self, method, arguments) -> switch (method.getName()) {
            case "getSize" -> size;
            case "getCenter" -> new Location(null, 1000, 0, -2000);
            default -> throw new UnsupportedOperationException(method.getName());
        });
        return (World) Proxy.newProxyInstance(WorldsTest.class.getClassLoader(), new Class<?>[] {World.class}, (self, method, arguments) -> switch (method.getName()) {
            case "getWorldBorder" -> border;
            case "getSpawnLocation" -> SPAWN;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    @Test
    void aNewMapReachesToTheBorder() {
        Worlds.FirstArea area = Worlds.firstArea(world(5001));
        Assertions.assertEquals(new Worlds.FirstArea(1000, -2000, 2501, 0), area);
        Assertions.assertNull(area.describe("world"), "there is nothing to explain");
        Assertions.assertEquals(40_000, Worlds.firstArea(world(80_000)).radius());
    }

    @Test
    void whoeverHasABorderFarAwayHearsWhatTheMapBeginsWith() {
        Worlds.FirstArea area = Worlds.firstArea(world(59_999_968));
        Assertions.assertEquals(new Worlds.FirstArea(120, -9, 3000, 29_999_984), area);
        String said = area.describe("my_world");
        for (String part : new String[] {"my_world", "29,999,984", "3,000", "120, -9", "radius", "worlds.yml", "/prettymap reload"}) {
            Assertions.assertTrue(said.contains(part), part + " in: " + said);
        }
    }

    private static @Nullable String tooLarge(int radius, int radiusZ, long memory) {
        return Worlds.tooLarge("My world", new MapArea(0, 0, radius, radiusZ, 63), memory);
    }

    @Test
    void onlyAnAreaThatNeedsMoreMemoryThanThereIsStaysAway() {
        long memory = 4L << 30;
        Assertions.assertNull(tooLarge(3000, 0, memory));
        Assertions.assertNull(tooLarge(98_304, 49_152, memory), "all of an Earth with a degree of 546 blocks");
        Assertions.assertNull(tooLarge(98_304, 49_152, 1L << 30), "also on a small server");
        String said = tooLarge(300_000, 0, memory);
        for (String part : new String[] {"My world", "300,000", "4.3 GB", "worlds.yml"}) {
            Assertions.assertTrue(said.contains(part), part + " in: " + said);
        }
    }

    /** Heights are kept for a square on the longer side. */
    @Test
    void aLongAndNarrowAreaNeedsMoreThanItsLand() {
        Assertions.assertNull(tooLarge(200_000, 5_000, 1L << 30));
        Assertions.assertNotNull(tooLarge(1_000_000, 2_000, 1L << 30));
        Assertions.assertNotNull(tooLarge(2_000, 1_000_000, 1L << 30));
    }

    /** One array holds the rough heights, and none can be larger than two billion bytes. */
    @Test
    void noMemoryIsEnoughForTheWholeWorldOfTheGame() {
        for (int radius : new int[] {3_000_000, 29_999_984, Integer.MAX_VALUE}) {
            String said = tooLarge(radius, 600, 1L << 40);
            Assertions.assertTrue(said.contains("about a million"), said);
        }
        Assertions.assertNull(tooLarge(1_000_000, 600, 1L << 40));
    }
}
