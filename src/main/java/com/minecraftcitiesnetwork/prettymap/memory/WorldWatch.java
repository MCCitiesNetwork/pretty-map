package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.Sched;
import com.minecraftcitiesnetwork.prettymap.anvil.FreshSaves;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out what is being built in a world, long before the server saves it. */
public final class WorldWatch {

    /** For trying out what happens on a server whose insides are others: {@code -Dprettymap.api-only=true}. */
    private static final String API_ONLY = "prettymap.api-only";

    /** What the server has of a world in memory. */
    public interface Watch extends LiveChunks {

        /** Looks after this area from now on. Main thread only. */
        void show(@NotNull MapArea area);

        /** Main thread only. */
        void stop();
    }

    private WorldWatch() {
    }

    /** Main thread only. */
    public static @NotNull Watch start(@NotNull Plugin plugin, @NotNull World world, @NotNull MapWorld shown,
                                            @NotNull BlockDefaults defaults) {
        MapArea area = shown.area();
        BlockNames names = new BlockNames(defaults);
        DetailReader details = new DetailReader(plugin, world, maps(plugin));
        plugin.getServer().getPluginManager().registerEvents(details, plugin);
        plugin.getServer().getPluginManager().registerEvents(details.entities(), plugin);
        if (!Boolean.getBoolean(API_ONLY)) {
            try {
                MemoryWatch watch = new MemoryWatch(plugin, world, ServerSections.find(chunkClass()), names,
                        new FreshSaves(new RegionFolder(shown.regions())), details);
                watch.show(area);
                plugin.getServer().getPluginManager().registerEvents(watch, plugin);
                return watch;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                plugin.getLogger().log(Level.INFO, "This server keeps its chunks in a way that the map does not know."
                        + " Changes by commands and some plugins show later.", ex);
            }
        }
        EventWatch watch = new EventWatch(plugin, world, names, details);
        watch.show(area);
        plugin.getServer().getPluginManager().registerEvents(watch, plugin);
        watch.runBy(Sched.timer(plugin, watch, 1, 1));
        return watch;
    }

    /** Null when only files can say what maps show. */
    private static @Nullable ServerMaps maps(@NotNull Plugin plugin) {
        if (Boolean.getBoolean(API_ONLY)) {
            return null;
        }
        try {
            return ServerMaps.find();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().log(Level.INFO, "This server keeps what maps show in a way that is not known."
                    + " Maps in item frames show what is on them once the server has saved them.", ex);
            return null;
        }
    }

    private static @NotNull Class<?> chunkClass() throws ClassNotFoundException {
        String server = Bukkit.getServer().getClass().getPackageName();
        return Class.forName(server + ".CraftChunk", true, Bukkit.getServer().getClass().getClassLoader())
                .asSubclass(Chunk.class);
    }
}
