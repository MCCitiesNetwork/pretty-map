package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.SavedMap;
import java.lang.reflect.Field;
import org.bukkit.Bukkit;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What maps show that the server has in memory, which the API does not tell. Plugins that paint on maps often put their colours into the very same place. */
final class ServerMaps {

    private final Class<?> kind;
    private final Field map;
    private final Field colours;

    private ServerMaps() throws ReflectiveOperationException {
        Class<?> server = Bukkit.getServer().getClass();
        this.kind = Class.forName(server.getPackageName() + ".map.CraftMapView", true, server.getClassLoader());
        this.map = this.kind.getDeclaredField("worldMap");
        this.map.setAccessible(true);
        this.colours = this.map.getType().getField("colors");
        if (this.colours.getType() != byte[].class) {
            throw new NoSuchFieldException("colors are no bytes");
        }
    }

    /** @throws ReflectiveOperationException when this server is built in another way */
    static @NotNull ServerMaps find() throws ReflectiveOperationException {
        return new ServerMaps();
    }

    /** A copy for whoever asks, or null when the server cannot tell. Main thread only. */
    @SuppressWarnings("deprecation")
    byte @Nullable [] colours(int number) {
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
