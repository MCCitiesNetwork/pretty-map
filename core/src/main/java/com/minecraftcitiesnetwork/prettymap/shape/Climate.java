package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What decides about the colours of a biome.
 *
 * @param grass    its own colour of grass, or null when that comes from how warm and wet it is
 * @param leaves   the same for leaves
 * @param modifier what is done to the colour of grass after that, as the game names it: none, dark_forest or swamp
 */
public record Climate(float temperature, float downfall, @Nullable Integer grass, @Nullable Integer leaves, int water,
                      @NotNull String modifier) {

    static final Climate PLAINS = new Climate(.8f, .4f, null, null, 0x3f76e4, "none");

    /** Reads the file of a biome in a data pack. */
    static @NotNull Climate read(@NotNull JsonObject biome) {
        JsonObject effects = biome.getAsJsonObject("effects");
        Integer water = colour(effects.get("water_color"));
        return new Climate(biome.get("temperature").getAsFloat(), biome.get("downfall").getAsFloat(),
                colour(effects.get("grass_color")), colour(effects.get("foliage_color")),
                water == null ? PLAINS.water : water,
                effects.has("grass_color_modifier") ? effects.get("grass_color_modifier").getAsString() : PLAINS.modifier);
    }

    /** @param colour as a number, or as {@code #3f76e4} */
    private static @Nullable Integer colour(@Nullable JsonElement colour) {
        return colour == null ? null : Integer.decode(colour.getAsString()) & 0xffffff;
    }
}
