package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.city.BiomeColours;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;

/** Works out the colours of biomes as the game does. Safe to use from several threads. */
final class BiomePaints {

    /** The colour maps are squares: from warm to cold, and from wet to dry. */
    private static final int MAP = 256;
    /** For when there are no colour maps: those of plains. */
    private static final int GRASS = 0x91bd59;
    private static final int LEAVES = 0x77ab2f;
    private static final int[] SWAMP_GRASS = {0x4c763c, 0x6a7039};
    private static final float SWAMP_SCALE = .0225f;
    private static final float SWAMP_BELOW = -.1f;

    private final Assets assets;
    private final Map<String, Climate> known;
    private final int[] grassMap;
    private final int[] leavesMap;
    private final SwampNoise noise = new SwampNoise();
    /** What a biome looks like: everywhere, or in the two kinds of places that a swamp has. */
    private final Map<String, BiomeColours[]> colours = new ConcurrentHashMap<>();
    private final Map<BiomeColours, BiomeColours> all = new ConcurrentHashMap<>();

    /** @param known the biomes that the server has. Those of the game itself are in its own file as well */
    BiomePaints(@NotNull Assets assets, @NotNull Map<String, Climate> known) {
        this.assets = assets;
        this.known = known;
        this.grassMap = map("colormap/grass", GRASS);
        this.leavesMap = map("colormap/foliage", LEAVES);
    }

    private int @NotNull [] map(@NotNull String name, int without) {
        int[] map = new int[MAP * MAP];
        Picture picture = this.assets.picture(name);
        for (int i = 0; i < map.length; i++) {
            map[i] = picture == null || picture.wide() != MAP || picture.high() != MAP ? without : (int) picture.dots()[0][i] << 16
                    | (int) picture.dots()[1][i] << 8 | (int) picture.dots()[2][i];
        }
        return map;
    }

    /** Equal colours are the same object. */
    @NotNull BiomeColours at(@NotNull String biome, int x, int z) {
        BiomeColours[] found = this.colours.get(biome);
        if (found == null) {
            found = this.colours.computeIfAbsent(biome, this::read);
        }
        return found[found.length == 1 || this.noise.at(x * SWAMP_SCALE, z * SWAMP_SCALE) < SWAMP_BELOW ? 0 : 1];
    }

    private @NotNull BiomeColours @NotNull [] read(@NotNull String biome) {
        Climate climate = this.known.containsKey(biome) ? this.known.get(biome) : this.assets.climate(biome);
        Climate used = climate == null ? Climate.PLAINS : climate;
        int grass = used.grass() == null ? of(this.grassMap, used) : used.grass();
        int leaves = used.leaves() == null ? of(this.leavesMap, used) : used.leaves();
        int[] shown = switch (used.modifier()) {
            case "dark_forest" -> new int[] {(grass & 0xfefefe) + 0x28340a >> 1};
            case "swamp" -> SWAMP_GRASS;
            default -> new int[] {grass};
        };
        return Arrays.stream(shown).mapToObj(one -> new BiomeColours(one, leaves, used.water()))
                .map(one -> this.all.computeIfAbsent(one, UnaryOperator.identity())).toArray(BiomeColours[]::new);
    }

    /** The grass of items, which are in no biome. */
    int grass(float temperature, float downfall) {
        return of(this.grassMap, temperature, downfall);
    }

    private static int of(int @NotNull [] map, @NotNull Climate climate) {
        return of(map, climate.temperature(), climate.downfall());
    }

    private static int of(int @NotNull [] map, float temperature, float downfall) {
        double warm = Math.clamp(temperature, 0f, 1f);
        double wet = Math.clamp(downfall, 0f, 1f) * warm;
        return map[(int) ((1 - wet) * (MAP - 1)) * MAP + (int) ((1 - warm) * (MAP - 1))];
    }

    /** Changes when any biome may look different. */
    long fingerprint() {
        return (Arrays.hashCode(this.grassMap) * 31L + Arrays.hashCode(this.leavesMap)) * 31 + new TreeMap<>(this.known).hashCode();
    }
}
