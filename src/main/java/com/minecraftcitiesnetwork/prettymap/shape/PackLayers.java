package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A pack may hold other files for some versions of the game. These lie in layers above the rest of it. */
final class PackLayers {

    static final String ASSETS = "assets";
    /** The number of a format that has no second part, when it is the last one that fits: all second parts do. */
    private static final int ANY = Integer.MAX_VALUE;

    private PackLayers() {
    }

    /**
     * The names of the folders in a pack that count, the winning one first.
     *
     * @param meta what the pack says about itself
     * @param game what the game says about itself, or null when nobody knows
     */
    static @NotNull List<String> of(@Nullable JsonObject meta, @Nullable JsonObject game) {
        List<String> layers = new ArrayList<>();
        layers.add(ASSETS);
        if (meta == null || game == null || !(meta.get("overlays") instanceof JsonObject overlays)
                || !(game.get("pack_version") instanceof JsonObject version) || !version.has("resource_major")) {
            return layers;
        }
        long format = number(version.get("resource_major").getAsInt(), version.get("resource_minor").getAsInt());
        for (JsonElement each : overlays.getAsJsonArray("entries")) {
            JsonObject layer = each.getAsJsonObject();
            if (first(layer) <= format && format <= last(layer)) {
                layers.addFirst(layer.get("directory").getAsString() + "/" + ASSETS);
            }
        }
        return layers;
    }

    private static long first(@NotNull JsonObject layer) {
        if (layer.has("min_format")) {
            return number(layer.get("min_format"), 0);
        }
        return switch (layer.get("formats")) {
            case JsonArray both -> number(both.get(0).getAsInt(), 0);
            case JsonObject both -> number(both.get("min_inclusive").getAsInt(), 0);
            case JsonElement one -> number(one.getAsInt(), 0);
        };
    }

    private static long last(@NotNull JsonObject layer) {
        if (layer.has("max_format")) {
            return number(layer.get("max_format"), ANY);
        }
        return switch (layer.get("formats")) {
            case JsonArray both -> number(both.get(1).getAsInt(), ANY);
            case JsonObject both -> number(both.get("max_inclusive").getAsInt(), ANY);
            case JsonElement one -> number(one.getAsInt(), ANY);
        };
    }

    /** A format is one number, or a list of two. */
    private static long number(@NotNull JsonElement format, int otherwise) {
        if (format instanceof JsonArray parts) {
            return number(parts.get(0).getAsInt(), parts.size() > 1 ? parts.get(1).getAsInt() : otherwise);
        }
        return number(format.getAsInt(), otherwise);
    }

    private static long number(int major, int minor) {
        return (long) major << 32 | minor;
    }
}
