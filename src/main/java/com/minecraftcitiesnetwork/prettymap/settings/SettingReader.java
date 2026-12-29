package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * Reads those settings of modules that somebody can write wrongly.
 *
 * @param problems hears of each setting that makes no sense. The usual value then takes its place
 */
public record SettingReader(@NotNull Consumer<String> problems) {

    public @NotNull List<String> list(@NotNull ConfigurationNode from, @NotNull List<String> usual) {
        try {
            return List.copyOf(from.getList(String.class, usual));
        } catch (SerializationException ex) {
            this.problems.accept(from.key() + " has to be a list");
            return usual;
        }
    }

    /** Null when neither a colour nor a usual one is there. */
    public @Nullable Integer colour(@NotNull ConfigurationNode from, @Nullable Integer usual) {
        if (from.raw() == null) {
            return usual;
        }
        Integer colour = colour(from.getString(""));
        if (colour == null) {
            this.problems.accept("the colour of " + from.key() + " has to look like \"#2b8a3e\", in quotes");
            return usual;
        }
        return colour;
    }

    /** Colours by name. The names are in small letters. */
    public @NotNull Map<String, Integer> colours(@NotNull ConfigurationNode from) {
        Map<String, Integer> colours = new HashMap<>();
        from.childrenMap().forEach((key, node) -> {
            Integer colour = colour(node, null);
            if (colour != null) {
                colours.put(String.valueOf(key).toLowerCase(Locale.ROOT), colour);
            }
        });
        return Map.copyOf(colours);
    }

    /** Names by name, such as icons of kinds of things. The first are in small letters. */
    public static @NotNull Map<String, String> names(@NotNull ConfigurationNode from) {
        Map<String, String> names = new HashMap<>();
        from.childrenMap().forEach((key, node) -> names.put(String.valueOf(key).toLowerCase(Locale.ROOT), node.getString("dot")));
        return Map.copyOf(names);
    }

    /**
     * Gives a point the icon that somebody wrote: the name of a picture, or a colour for a dot of that colour.
     *
     * @param own what the pictures that come with the module are called on the map, by the names that owners write
     */
    public static @NotNull Marker.Builder wear(@NotNull Marker.Builder point, @NotNull String icon, @NotNull Map<String, String> own) {
        Integer colour = colour(icon);
        return colour == null ? point.icon(own.getOrDefault(icon, icon)) : point.icon("dot").colour(colour);
    }

    /** The colour in a text such as "#2b8a3e". Null when it is something else. */
    public static @Nullable Integer colour(@NotNull String text) {
        return text.matches("#[0-9a-fA-F]{6}") ? Integer.valueOf(text.substring(1), 16) : null;
    }
}
