package com.minecraftcitiesnetwork.prettymap.memory;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/** Writes kinds of block as Minecraft's files do: the bare name when nothing is special about it, or all properties. */
final class BlockNames {

    private final Function<String, Map<String, String>> defaults;

    /** @param defaults the properties of a block when nothing else is said */
    BlockNames(@NotNull Function<String, Map<String, String>> defaults) {
        this.defaults = defaults;
    }

    /**
     * @param name       as {@code minecraft:oak_stairs}
     * @param properties as {@code half=top,facing=north}, in any order; may be empty
     */
    @NotNull String saved(@NotNull String name, @NotNull String properties) {
        Map<String, String> sorted = properties(properties);
        if (sorted.isEmpty() || sorted.equals(this.defaults.apply(name))) {
            return name;
        }
        StringBuilder out = new StringBuilder(name).append('[');
        sorted.forEach((key, value) -> out.append(key).append('=').append(value).append(','));
        out.setCharAt(out.length() - 1, ']');
        return out.toString();
    }

    /** Reads {@code half=top,facing=north}. */
    static @NotNull Map<String, String> properties(@NotNull String text) {
        Map<String, String> sorted = new TreeMap<>();
        for (String pair : text.isEmpty() ? new String[0] : text.split(",")) {
            int equals = pair.indexOf('=');
            sorted.put(pair.substring(0, equals), pair.substring(equals + 1));
        }
        return sorted;
    }
}
