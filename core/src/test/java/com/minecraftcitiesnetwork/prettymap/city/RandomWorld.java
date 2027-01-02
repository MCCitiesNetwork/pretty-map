package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/** A small made-up city in memory, in which random things are built and torn down. */
public final class RandomWorld implements PatchBuilder.Chunks {

    /** Air stands first, and its number is 0. */
    public static final List<String> KINDS = List.of("minecraft:air", "minecraft:stone", "minecraft:glass",
            "minecraft:water", "minecraft:fern", "minecraft:oak_leaves", "minecraft:oak_slab", "minecraft:bricks",
            "minecraft:black_concrete");
    public static final List<String> BIOMES = List.of("minecraft:plains", "test:dry", "test:marsh", "test:cold");
    private static final int STONE = 1;
    private static final int GLASS = 2;
    private static final int WATER = 3;
    private static final int BRICKS = 7;
    private static final int SECTIONS = 24;
    private static final int GROUND = 40;

    private final Random random;
    /** Blocks from west to east, then north to south, then up, as numbers of {@link #KINDS}. */
    private final Map<ChunkPlace, byte[][]> chunks = new HashMap<>();
    /** Where no biome is, there are plains. In the order x, z, y, each for 4 x 4 x 4 blocks. */
    private final Map<ChunkPlace, String[]> biomes = new HashMap<>();
    private final Set<ChunkPlace> built = new HashSet<>();
    /** What {@link #at} gave last. Making it takes longer than drawing it, and most chunks are asked for again and again. */
    private final Map<ChunkPlace, List<ChunkSection>> given = new HashMap<>();
    /** The western walls of large halls: x, z, deep and high. */
    private final List<int[]> fronts = new ArrayList<>();

    /** All chunks from one to another, both included. */
    public RandomWorld(@NotNull Random random, @NotNull ChunkPlace from, @NotNull ChunkPlace to) {
        this.random = random;
        for (int z = from.z(); z <= to.z(); z++) {
            for (int x = from.x(); x <= to.x(); x++) {
                this.chunks.put(new ChunkPlace(x, z), new byte[SECTIONS][]);
            }
        }
        fill(from.x() * 16, 0, from.z() * 16, to.x() * 16 + 15, GROUND, to.z() * 16 + 15, STONE);
        int size = (to.x() - from.x() + 1) * (to.z() - from.z() + 1);
        for (int i = 0; i < size; i++) {
            house(from.x() * 16 + random.nextInt((to.x() - from.x() + 1) * 16),
                    from.z() * 16 + random.nextInt((to.z() - from.z() + 1) * 16));
        }
        for (int i = 0; i < size / 8; i++) {
            biome(from.x() * 16 + random.nextInt((to.x() - from.x() + 1) * 16),
                    from.z() * 16 + random.nextInt((to.z() - from.z() + 1) * 16));
        }
        this.built.clear();
    }

    /** Another biome near a block, mostly from top to bottom. */
    private void biome(int x, int z) {
        String name = BIOMES.get(this.random.nextInt(BIOMES.size()));
        int fromY = this.random.nextInt(3) == 0 ? this.random.nextInt(SECTIONS * 4) : 0;
        int wide = this.random.nextInt(40);
        int deep = this.random.nextInt(40);
        biome(x, fromY * 4, z, x + wide, SECTIONS * 16 - 1, z + deep, name);
    }

    /** Heights are counted from the bottom of the world. Biomes fill 4 x 4 x 4 blocks each. */
    public void biome(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, @NotNull String name) {
        for (int cellZ = fromZ >> 2; cellZ <= toZ >> 2; cellZ++) {
            for (int cellX = fromX >> 2; cellX <= toX >> 2; cellX++) {
                ChunkPlace place = new ChunkPlace(cellX >> 2, cellZ >> 2);
                if (this.chunks.containsKey(place)) {
                    String[] all = this.biomes.computeIfAbsent(place, key -> plains());
                    for (int y = fromY >> 2; y <= toY >> 2; y++) {
                        all[(y * 4 + (cellZ & 3)) * 4 + (cellX & 3)] = name;
                    }
                    noteBuilt(place);
                }
            }
        }
    }

    private static @NotNull String @NotNull [] plains() {
        String[] all = new String[SECTIONS * 64];
        Arrays.fill(all, "minecraft:plains");
        return all;
    }

    private void house(int x, int z) {
        int wide = 4 + this.random.nextInt(30);
        int deep = 4 + this.random.nextInt(30);
        int from = GROUND - this.random.nextInt(12);
        int to = GROUND + 3 + this.random.nextInt(24);
        fill(x, from, z, x + wide, to, z + deep, this.random.nextBoolean() ? BRICKS : STONE);
        fill(x + 1, from + 1, z + 1, x + wide - 1, to - 1, z + deep - 1, this.random.nextInt(8) == 0 ? WATER : 0);
        // A window, a door, or a hole in the roof
        switch (this.random.nextInt(4)) {
            case 0 -> fill(x, to - 3, z + 1, x, to - 2, z + deep - 1, GLASS);
            case 1 -> fill(x + 2, GROUND + 1, z, x + 2, GROUND + 2, z, 0);
            case 2 -> fill(x + 2, to, z + 2, x + 3, to, z + 3, this.random.nextBoolean() ? GLASS : 0);
            default -> fill(x, from, z + 2, x + wide, from + 2, z + 3, 0);
        }
    }

    /** Builds or tears down something near a block. */
    public void change(int x, int z) {
        int kind = this.random.nextInt(3) == 0 ? 0 : this.random.nextInt(KINDS.size());
        int y = this.random.nextInt(12) == 0 ? this.random.nextInt(SECTIONS * 16) : GROUND - 14 + this.random.nextInt(44);
        switch (this.random.nextInt(11)) {
            case 0 -> fill(x, y, z, x + this.random.nextInt(24), y + this.random.nextInt(8),
                    z + this.random.nextInt(24), kind);
            case 1 -> house(x, z);
            case 4 -> biome(x, z);
            case 5 -> platform(x, z);
            case 6 -> hall(x, z);
            // A shaft or a mast, up to the top of the world
            case 2 -> fill(x, y, z, x, this.random.nextInt(3) == 0 ? SECTIONS * 16 - 1 : y + 20, z, kind);
            // Nothing is left, not even the ground
            case 3 -> fill(x, 0, z, x + this.random.nextInt(4), SECTIONS * 16 - 1, z + this.random.nextInt(4), 0);
            default -> fill(x, y, z, x, y, z, kind);
        }
    }

    /** Something wide that floats, or a hole through all that is there. */
    private void platform(int x, int z) {
        int wide = 20 + this.random.nextInt(130);
        int deep = 20 + this.random.nextInt(130);
        int y = GROUND + 10 + this.random.nextInt(120);
        fill(x - wide / 2, y, z - deep / 2, x + wide / 2, y + this.random.nextInt(4), z + deep / 2,
                this.random.nextInt(4) == 0 ? 0 : this.random.nextBoolean() ? BRICKS : STONE);
    }

    /** One that is wide and high, or another front for one of those that are there: that changes what is seen far behind it. */
    private void hall(int x, int z) {
        if (this.fronts.isEmpty() || this.random.nextInt(3) == 0) {
            int wide = 40 + this.random.nextInt(110);
            int deep = 40 + this.random.nextInt(110);
            int high = 34 + this.random.nextInt(50);
            fill(x, GROUND, z, x + wide, GROUND + high, z + deep, BRICKS);
            fill(x + 1, GROUND + 1, z + 1, x + wide - 1, GROUND + high - 1, z + deep - 1, 0);
            this.fronts.add(new int[] {x, z, deep, high});
        }
        int[] front = this.fronts.get(this.random.nextInt(this.fronts.size()));
        fill(front[0], GROUND + 1, front[1] + 1, front[0], GROUND + front[3] - 1, front[1] + front[2] - 1,
                this.random.nextBoolean() ? 0 : BRICKS);
    }

    /** Heights are counted from the bottom of the world. */
    public void fill(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, int kind) {
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = fromX; x <= toX; x++) {
                ChunkPlace place = new ChunkPlace(x >> 4, z >> 4);
                byte[][] sections = this.chunks.get(place);
                boolean isOther = false;
                for (int y = fromY; sections != null && y <= Math.min(toY, SECTIONS * 16 - 1); y++) {
                    if (sections[y >> 4] == null) {
                        sections[y >> 4] = new byte[4096];
                    }
                    byte[] section = sections[y >> 4];
                    int at = (y & 15) << 8 | (z & 15) << 4 | x & 15;
                    if (section[at] != kind) {
                        section[at] = (byte) kind;
                        isOther = true;
                    }
                }
                if (isOther) {
                    noteBuilt(place);
                }
            }
        }
    }

    private void noteBuilt(@NotNull ChunkPlace place) {
        this.built.add(place);
        this.given.remove(place);
    }

    /** What {@link #copy} gives. */
    public record Copy(@NotNull Map<ChunkPlace, byte[][]> chunks, @NotNull Map<ChunkPlace, String[]> biomes) {
    }

    /** Everything as it is now, to go back to. */
    public @NotNull Copy copy() {
        Map<ChunkPlace, byte[][]> copy = new HashMap<>();
        this.chunks.forEach((place, sections) -> {
            byte[][] all = new byte[SECTIONS][];
            for (int i = 0; i < SECTIONS; i++) {
                all[i] = sections[i] == null ? null : sections[i].clone();
            }
            copy.put(place, all);
        });
        Map<ChunkPlace, String[]> biomes = new HashMap<>();
        this.biomes.forEach((place, all) -> biomes.put(place, all.clone()));
        return new Copy(copy, biomes);
    }

    /** Goes back to how everything was, as after a crash. */
    public void restore(@NotNull Copy copy) {
        this.chunks.clear();
        this.chunks.putAll(copy.chunks);
        this.biomes.clear();
        this.biomes.putAll(copy.biomes);
        this.built.clear();
        this.given.clear();
    }

    /** The chunks that are different since this was last asked. */
    public @NotNull Set<ChunkPlace> built() {
        Set<ChunkPlace> built = Set.copyOf(this.built);
        this.built.clear();
        return built;
    }

    public @NotNull Set<ChunkPlace> all() {
        return this.chunks.keySet();
    }

    @Override
    public @NotNull List<ChunkSection> at(int chunkX, int chunkZ) {
        return this.given.computeIfAbsent(new ChunkPlace(chunkX, chunkZ), this::pack);
    }

    /** Whoever draws gets the same sections again and again, so nobody may write into them. */
    public void checkThatNobodyWroteIntoIt() {
        this.given.forEach((place, sections) -> Assertions.assertEquals(fingerprints(pack(place)), fingerprints(sections), place.toString()));
    }

    private static @NotNull List<Integer> fingerprints(@NotNull List<ChunkSection> sections) {
        return sections.stream().map(ChunkSection::fingerprint).toList();
    }

    private @NotNull List<ChunkSection> pack(@NotNull ChunkPlace place) {
        byte[][] sections = this.chunks.get(place);
        String[] biomes = this.biomes.containsKey(place) ? this.biomes.get(place) : plains();
        List<ChunkSection> out = new ArrayList<>();
        for (int y = 0; sections != null && y < SECTIONS; y++) {
            out.add(section(y - 4, sections[y], Biomes.of(Arrays.copyOfRange(biomes, y * 64, y * 64 + 64))));
        }
        return List.copyOf(out);
    }

    /** As Minecraft writes it: only the kinds that are there, in the order in which they are met. */
    private static @NotNull ChunkSection section(int y, byte[] blocks, @NotNull Biomes biomes) {
        if (blocks == null) {
            return new ChunkSection(y, new String[] {KINDS.getFirst()}, null, biomes);
        }
        List<String> kinds = new ArrayList<>();
        int[] places = new int[KINDS.size()];
        long[] data = new long[256];
        for (int i = 0; i < blocks.length; i++) {
            int kind = blocks[i];
            if (places[kind] == 0) {
                kinds.add(KINDS.get(kind));
                places[kind] = kinds.size();
            }
            data[i / 16] |= (long) (places[kind] - 1) << i % 16 * 4;
        }
        if (kinds.size() == 1) {
            return new ChunkSection(y, kinds.toArray(String[]::new), null, biomes);
        }
        return new ChunkSection(y, kinds.toArray(String[]::new), data, biomes);
    }

    /** What the kinds look like. */
    public static final class KnownLooks implements Looks {

        private static final int[] COLOURS = {0, 0x808080, 0xddeeff, 0, 0, 0, 0xa08050, 0x903020,
                0x101010};
        /** What a biome paints. Looked up for every block, so it stands here already. */
        private static final int[] PAINTED = KINDS.stream().mapToInt(kind -> switch (kind) {
            case "minecraft:fern" -> BiomeColours.GRASS;
            case "minecraft:oak_leaves" -> BiomeColours.LEAVES;
            case "minecraft:water" -> BiomeColours.WATER;
            default -> 0;
        }).toArray();
        private static final List<BiomeColours> PAINTS = List.of(new BiomeColours(0x90c050, 0x70a030, 0x4070e0),
                new BiomeColours(0xc0b050, 0xa0a020, 0x4070e0), new BiomeColours(0x607030, 0x607030, 0x607060),
                new BiomeColours(0x80b090, 0x60a080, 0x3030c0));
        private static final float[] FILLS = {0, 1, 1, 1, 0, 1, .6f, 1, 1};

        @Override
        public int numberOf(@NotNull String state) {
            return KINDS.indexOf(state);
        }

        @Override
        public boolean isSolid(int state) {
            return state == STONE || state >= BRICKS && state < ROOM;
        }

        @Override
        public boolean isGlass(int state) {
            return state == GLASS;
        }

        @Override
        public boolean isWater(int state) {
            return state == WATER;
        }

        @Override
        public int colour(int state) {
            return PAINTED[state] << 24 | COLOURS[state];
        }

        @Override
        public int painted(int state) {
            return PAINTED[state] == 0 ? 0 : 0x909090;
        }

        @Override
        public @NotNull BiomeColours biome(@NotNull String name, int x, int z) {
            return PAINTS.get(BIOMES.indexOf(name));
        }

        @Override
        public float fill(int state) {
            return FILLS[state];
        }
    }
}
