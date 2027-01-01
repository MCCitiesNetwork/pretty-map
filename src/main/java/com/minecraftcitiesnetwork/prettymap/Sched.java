package com.minecraftcitiesnetwork.prettymap;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.concurrent.Executor;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Every task goes through Paper's schedulers for regions, which both Paper and Folia have, so one jar runs on both. */
public final class Sched {

    private Sched() {
    }

    /** What the rest of the map calls the main thread: on Folia the global region. */
    public static void main(@NotNull Plugin plugin, @NotNull Runnable work) {
        plugin.getServer().getGlobalRegionScheduler().run(plugin, task -> work.run());
    }

    public static void later(@NotNull Plugin plugin, @NotNull Runnable work, long ticks) {
        plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, task -> work.run(), Math.max(1, ticks));
    }

    public static @NotNull ScheduledTask timer(@NotNull Plugin plugin, @NotNull Runnable work, long delay, long period) {
        return plugin.getServer().getGlobalRegionScheduler().runAtFixedRate(plugin, task -> work.run(), Math.max(1, delay), Math.max(1, period));
    }

    public static void async(@NotNull Plugin plugin, @NotNull Runnable work) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> work.run());
    }

    public static @NotNull Executor mainExecutor(@NotNull Plugin plugin) {
        return work -> main(plugin, work);
    }

    /** On the thread that owns this chunk. */
    public static void region(@NotNull Plugin plugin, @NotNull World world, int chunkX, int chunkZ, @NotNull Runnable work) {
        plugin.getServer().getRegionScheduler().run(plugin, world, chunkX, chunkZ, task -> work.run());
    }

    /** On the thread that owns this entity; nothing happens when it is gone by then. */
    public static void entity(@NotNull Plugin plugin, @NotNull Entity entity, @NotNull Runnable work, long ticks) {
        entity.getScheduler().runDelayed(plugin, task -> work.run(), null, Math.max(1, ticks));
    }
}
