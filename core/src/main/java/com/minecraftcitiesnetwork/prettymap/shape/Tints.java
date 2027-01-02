package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.city.BiomeColours;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Minecraft paints grass, leaves and water while it draws them. */
final class Tints {

    /**
     * The page paints these itself. It has room for eight. The three after the first are those of {@link BiomeColours}: here
     * they are white, as each biome has its own.
     */
    static final double[][] SHADES = {{1, 1, 1}, {1, 1, 1}, {1, 1, 1}, {1, 1, 1}, {.38, .60, .38}, {.50, .65, .33}, {.13, .50, .19}};

    static final Tint NONE = new Tint(0, Pictures.UNPAINTED);
    private static final Tint GRASS = new Tint(BiomeColours.GRASS, Pictures.UNPAINTED);
    private static final Tint LEAVES = new Tint(BiomeColours.LEAVES, Pictures.UNPAINTED);
    private static final Tint SPRUCE = new Tint(4, Pictures.UNPAINTED);
    private static final Tint BIRCH = new Tint(5, Pictures.UNPAINTED);
    private static final Tint LILY = new Tint(6, Pictures.UNPAINTED);
    private static final Tint DRY_LEAVES = painted(0xa37546);
    private static final int GROWN = 7;

    /**
     * @param shade its place in {@link #SHADES}
     * @param paint what the picture itself is painted with, for colours that are too rare for a shade
     */
    record Tint(int shade, int paint) {
    }

    private Tints() {
    }

    /** Whether each biome has its own colour for a shade. */
    static boolean isOfBiome(int shade) {
        return shade >= BiomeColours.GRASS && shade <= BiomeColours.WATER;
    }

    /** The same blocks as in the game's own list. @param layer the {@code tintindex} of the face */
    static @NotNull Tint of(@NotNull String block, int layer, @NotNull Map<String, String> properties) {
        int painted = block.equals("pink_petals") || block.equals("wildflowers") ? 1 : 0;
        if (layer != painted) {
            return NONE;
        }
        return switch (block) {
            case "grass_block", "short_grass", "tall_grass", "fern", "large_fern", "potted_fern", "bush", "sugar_cane",
                 "pink_petals", "wildflowers" -> GRASS;
            case "oak_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "vine" -> LEAVES;
            case "spruce_leaves" -> SPRUCE;
            case "birch_leaves" -> BIRCH;
            case "leaf_litter" -> DRY_LEAVES;
            case "lily_pad" -> LILY;
            case "water_cauldron" -> new Tint(BiomeColours.WATER, Pictures.UNPAINTED);
            case "attached_melon_stem", "attached_pumpkin_stem" -> stem(GROWN);
            case "melon_stem", "pumpkin_stem" -> stem(number(properties, "age"));
            case "redstone_wire" -> redstone(number(properties, "power") / 15.);
            default -> NONE;
        };
    }

    private static int number(@NotNull Map<String, String> properties, @NotNull String name) {
        return Integer.parseInt(properties.getOrDefault(name, "0"));
    }

    private static @NotNull Tint painted(int colour) {
        return new Tint(0, colour);
    }

    private static @NotNull Tint stem(int age) {
        return painted(age * 32 << 16 | 255 - age * 8 << 8 | age * 4);
    }

    /** @param power from 0 to 1 */
    private static @NotNull Tint redstone(double power) {
        double red = power * .6 + (power > 0 ? .4 : .3);
        double green = Math.clamp(power * power * .7 - .5, 0, 1);
        double blue = Math.clamp(power * power * .6 - .7, 0, 1);
        return painted((int) (red * 255) << 16 | (int) (green * 255) << 8 | (int) (blue * 255));
    }
}
