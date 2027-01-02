package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

/**
 * Fails when a map takes much more or less space, or drawing it memory, than when somebody last looked. Both hardly differ from run to
 * run, unlike time. If more is worth it, put the new number here.
 */
@Execution(ExecutionMode.CONCURRENT)
class DrawingCostTest {

    /** In chunks, from the middle to each side: 3 x 3 patches. */
    private static final int REACH = 24;
    private static final int BLOCKS = REACH * 16;
    private static final long LATER = 1L << 42;
    /** The test never puts a kind of block on disk. */
    private static final WorldDrawing.Shapes NO_NAMES = () -> new DrawnLooks(0, 0, 0);
    private static final double MORE_SPACE = 1.05;
    private static final double MORE_MEMORY = 1.10;

    /** What the finished map takes on disk, in bytes. */
    private static final long SPACE = 492_500;
    /** What drawing asks Java for from beginning to end, in bytes, also what it lets go of at once. */
    private static final long MEMORY = 128_900_000;
    /** What a builder keeps to draw patch after patch, in bytes. */
    private static final long KEPT = 39_900_000;

    @TempDir
    private Path folder;
    /** The one that was drawn last. */
    private WorldDrawing last;

    /** Hills, a lake, tunnels, trees and houses. A few houses alone would hide what land costs. */
    private static @NotNull RandomWorld land() {
        RandomWorld world = new RandomWorld(new Random(1), new ChunkPlace(-REACH, -REACH), new ChunkPlace(REACH - 1, REACH - 1));
        Random random = new Random(2);
        int stone = RandomWorld.KINDS.indexOf("minecraft:stone");
        int water = RandomWorld.KINDS.indexOf("minecraft:water");
        int leaves = RandomWorld.KINDS.indexOf("minecraft:oak_leaves");
        for (int hill = 0; hill < 40; hill++) {
            int x = random.nextInt(2 * BLOCKS) - BLOCKS;
            int z = random.nextInt(BLOCKS) - BLOCKS;
            int wide = 20 + random.nextInt(50);
            int high = 8 + random.nextInt(30);
            for (int dz = -wide; dz <= wide; dz++) {
                for (int dx = -wide; dx <= wide; dx++) {
                    int top = high - high * (dx * dx + dz * dz) / (wide * wide);
                    if (top > 0) {
                        world.fill(x + dx, 41, z + dz, x + dx, 40 + top, z + dz, stone);
                    }
                }
            }
        }
        for (int tunnel = 0; tunnel < 60; tunnel++) {
            int x = random.nextInt(2 * BLOCKS) - BLOCKS;
            int z = random.nextInt(BLOCKS) - BLOCKS;
            int y = 10 + random.nextInt(40);
            world.fill(x, y, z, x + 5 + random.nextInt(60), y + 4, z + 5, 0);
            world.fill(x, y, z, x + 3, 80, z + 3, 0);
        }
        world.fill(-BLOCKS, 36, 100, -100, 40, BLOCKS - 1, water);
        for (int tree = 0; tree < 1500; tree++) {
            int x = random.nextInt(2 * BLOCKS) - BLOCKS;
            int z = random.nextInt(2 * BLOCKS) - BLOCKS;
            int y = 45 + random.nextInt(20);
            world.fill(x - 2, y, z - 2, x + 2, y + 3, z + 2, leaves);
        }
        return world;
    }

    private static long asked() {
        return ((ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
    }

    private static long size(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            long size = 0;
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                size += Files.size(file);
            }
            return size;
        }
    }

    private static void draw(@NotNull WorldDrawing map, @NotNull PatchBuilder builder) throws IOException {
        map.look(0);
        map.notice(0);
        for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null; task = NextTask.of(map, LATER)) {
            map.draw(task, builder, NO_NAMES, false);
        }
        map.show(LATER, change -> { });
        map.save(LATER);
    }

    /** Gives what drawing one map took from Java. */
    private long draw(@NotNull String name, @NotNull PatchBuilder builder, @NotNull ReadThreads threads) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), new MapArea(0, 0, BLOCKS, 63),
                WorldKind.LAND), this.folder.resolve(name), LiveChunks.NONE, () -> false, new PropFiles(this.folder),
                new HeadSkins(this.folder, () -> SkinWebsites.NONE, numbers -> { }, Logger.getLogger("test")), new BannerFiles(this.folder), new MapPictures(this.folder, null, Logger.getLogger("test")), threads, () -> false, Logger.getLogger("test"));
        map.showLooks(new RandomWorld.KnownLooks());
        long before = asked();
        draw(map, builder);
        long asked = asked() - before;
        this.last = map;
        return asked;
    }

    private static void check(@NotNull String what, long now, long before, double most) {
        String numbers = String.format("%s: %,d bytes, it was %,d", what, now, before);
        Logger.getLogger("test").info(numbers);
        Assertions.assertTrue(now <= before * most, numbers);
        // Otherwise it could grow back unnoticed
        Assertions.assertTrue(now * most >= before, () -> numbers + ". Good! Put the new number into this test");
    }

    @Test
    void costsAsMuchAsBefore() throws IOException {
        RandomWorld world = land();
        TestWorld.write(this.folder.resolve("region"), 1, world.all(), chunk -> world.at(chunk.x(), chunk.z()));
        try (ReadThreads threads = new ReadThreads()) {
            // The first one also pays for what Java loads only once
            draw("first", new PatchBuilder(new RandomWorld.KnownLooks()), threads);
            PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
            long withBuilder = draw("second", builder, threads);
            long asked = draw("third", builder, threads);
            while (this.last.tidy(LATER)) {
                // One file each time
            }
            Assertions.assertAll(
                    () -> check("The map takes", size(this.folder.resolve("third")), SPACE, MORE_SPACE),
                    () -> check("Drawing takes", asked, MEMORY, MORE_MEMORY),
                    () -> check("A builder keeps", withBuilder - asked, KEPT, MORE_MEMORY));
        }
    }
}
