package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import java.lang.reflect.Proxy;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.jetbrains.annotations.NotNull;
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

    private static @NotNull WorldSettings settings(int radius, int radiusZ) {
        return new WorldSettings("my_world", "My world", 0, 0, radius, radiusZ, null, null);
    }

    @Test
    void onlyAnAreaThatNeedsMoreMemoryThanThereIsStaysAway() {
        long memory = 4L << 30;
        Assertions.assertNull(Worlds.tooLarge(settings(3000, 0), memory));
        Assertions.assertNull(Worlds.tooLarge(settings(98_304, 49_152), memory), "all of an Earth with a degree of 546 blocks");
        String said = Worlds.tooLarge(settings(29_999_984, 0), memory);
        for (String part : new String[] {"My world", "29,999,984", "4.3 GB", "worlds.yml"}) {
            Assertions.assertTrue(said.contains(part), part + " in: " + said);
        }
        Assertions.assertNotNull(Worlds.tooLarge(settings(Integer.MAX_VALUE, Integer.MAX_VALUE), memory));
    }
}
