package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.SavedMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.IntPredicate;
import org.bukkit.Bukkit;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What maps show that the server has in memory, which the API does not tell. Plugins that paint on maps often put their colours into the very same place. */
final class ServerMaps {

    private final Class<?> kind;
    private final Field map;
    private final Field colours;
    private final IntPredicate inMemory;

    private ServerMaps() throws ReflectiveOperationException {
        Class<?> server = Bukkit.getServer().getClass();
        this.kind = Class.forName(server.getPackageName() + ".map.CraftMapView", true, server.getClassLoader());
        this.map = this.kind.getDeclaredField("worldMap");
        this.map.setAccessible(true);
        this.colours = this.map.getType().getField("colors");
        if (this.colours.getType() != byte[].class) {
            throw new NoSuchFieldException("colors are no bytes");
        }
        this.inMemory = inMemory(server.getMethod("getServer").invoke(Bukkit.getServer()));
    }

    /** @throws ReflectiveOperationException when this server is built in another way */
    static @NotNull ServerMaps find() throws ReflectiveOperationException {
        return new ServerMaps();
    }

    /**
     * Which maps the server has in memory. Newer ones let go of those that nobody looks at, once they are saved. All, when it never does that.
     *
     * @param server the one inside that of Bukkit
     */
    static @NotNull IntPredicate inMemory(@NotNull Object server) {
        try {
            Object cache = server.getClass().getField("mapDataCache").get(server);
            Field field = cache.getClass().getDeclaredField("loaded");
            field.setAccessible(true);
            Object loaded = field.get(cache);
            Method holds = loaded.getClass().getMethod("containsKey", int.class);
            return map -> {
                try {
                    return (boolean) holds.invoke(loaded, map);
                } catch (ReflectiveOperationException ex) {
                    return true;
                }
            };
        } catch (ReflectiveOperationException ex) {
            return map -> true;
        }
    }

    /**
     * A copy for whoever asks, or null when the server cannot tell. Main thread only. What is not in memory is left to the files, which say the same
     * then: the server would read them right here, in the middle of a tick.
     */
    @SuppressWarnings("deprecation")
    byte @Nullable [] colours(int number) {
        if (!this.inMemory.test(number)) {
            return null;
        }
        MapView view = Bukkit.getMap(number);
        if (!this.kind.isInstance(view)) {
            return null;
        }
        try {
            byte[] all = (byte[]) this.colours.get(this.map.get(view));
            return all == null || all.length != SavedMap.DOTS ? null : all.clone();
        } catch (IllegalAccessException ex) {
            return null;
        }
    }
}
