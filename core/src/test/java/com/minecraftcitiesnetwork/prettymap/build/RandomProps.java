package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** Chairs and lamps in a made-up city, which come and go at random. */
final class RandomProps implements Props {

    private static final List<Float> STRAIGHT = List.of(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f);
    private static final List<Float> SMALL = List.of(0f, 0f, .5f, 0f, .5f, 0f, -.5f, 0f, 0f);

    private final Random random;
    private final int edge;
    private Map<ChunkPlace, List<Placed>> chunks = new HashMap<>();
    private Map<ChunkPlace, List<Placed>> saved = Map.of();
    private final Set<ChunkPlace> changed = new HashSet<>();

    /** @param edge how many chunks the city goes from its middle */
    RandomProps(@NotNull Random random, int edge) {
        this.random = random;
        this.edge = edge;
        for (int i = 0; i < 2000; i++) {
            add();
        }
    }

    private void add() {
        double x = this.random.nextDouble(-this.edge * 16, this.edge * 16);
        double z = this.random.nextDouble(-this.edge * 16, this.edge * 16);
        ChunkPlace chunk = new ChunkPlace((int) Math.floor(x / 16), (int) Math.floor(z / 16));
        List<Placed> now = new ArrayList<>(in(chunk));
        now.add(new Placed("test:chair" + this.random.nextInt(9) + " none 0.0 -1", x, this.random.nextInt(-40, 10) + .5, z,
                this.random.nextBoolean() ? STRAIGHT : SMALL));
        this.chunks.put(chunk, now);
        this.changed.add(chunk);
    }

    void change() {
        add();
        List<ChunkPlace> all = new ArrayList<>(this.chunks.keySet());
        ChunkPlace chunk = all.get(this.random.nextInt(all.size()));
        List<Placed> now = new ArrayList<>(in(chunk));
        // The order must not count
        Collections.shuffle(now, this.random);
        if (!now.isEmpty()) {
            now.removeLast();
        }
        this.chunks.put(chunk, now);
        this.changed.add(chunk);
    }

    void save() {
        this.saved = new HashMap<>(this.chunks);
    }

    void restore() {
        this.chunks = new HashMap<>(this.saved);
        this.changed.clear();
    }

    /** The same, for a map that never hears of changes. */
    @NotNull Props now() {
        return new Props() {

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public @NotNull Collection<ChunkPlace> chunks() {
                return RandomProps.this.chunks();
            }

            @Override
            public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
                return RandomProps.this.in(chunk);
            }

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                return List.of();
            }
        };
    }

    @Override
    public boolean isReady() {
        return true;
    }

    @Override
    public @NotNull Collection<ChunkPlace> chunks() {
        return this.chunks.keySet();
    }

    @Override
    public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
        return this.chunks.getOrDefault(chunk, List.of());
    }

    @Override
    public @NotNull Collection<ChunkPlace> changed() {
        Set<ChunkPlace> now = Set.copyOf(this.changed);
        this.changed.clear();
        return now;
    }
}
