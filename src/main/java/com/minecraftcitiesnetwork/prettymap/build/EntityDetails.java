package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.DetailSource;
import com.minecraftcitiesnetwork.prettymap.anvil.EntityFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Paintings, item frames and whatever else stands in a world without being a block, out of its files. Only the thread of the map uses it. */
final class EntityDetails implements DetailSource {

    /** What was another one so many times in a row moves on its own, and would have the map draw all day. */
    private static final int MOST_MOVES = 3;
    /** Some plugins put up their displays anew all the time, each with another id. Those that nobody has seen for longest are forgotten. */
    static final int MOST_KNOWN = 1 << 16;

    /** How often something was another one each time somebody looked. */
    private record Moves(int look, int times) {
    }

    private final EntityFolder.Chunks files;
    private final Supplier<Map<String, String>> paintings;
    private final Map<UUID, Moves> moves = new LinkedHashMap<>(16, .75f, true) {

        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<UUID, Moves> eldest) {
            return size() > MOST_KNOWN;
        }
    };

    /** @param regions where the blocks of the world lie. Its entities are next to them. @param paintings as {@link LiveChunks#paintings} */
    EntityDetails(@NotNull Path regions, @NotNull Supplier<Map<String, String>> paintings) {
        this.files = new EntityFolder.Chunks(regions.resolveSibling("entities"));
        this.paintings = paintings;
    }

    @Override
    public @NotNull Path file(int regionX, int regionZ) {
        return this.files.file(regionX, regionZ);
    }

    @Override
    public int @Nullable [] savedAt(int regionX, int regionZ) throws IOException {
        return this.files.savedAt(regionX, regionZ);
    }

    @Override
    public @Nullable List<BlockDetail> details(int chunkX, int chunkZ, @NotNull Set<BlockDetail.Kind> sought) throws IOException {
        List<SavedEntity> entities = this.files.read(chunkX, chunkZ);
        if (entities == null) {
            return null;
        }
        List<LiveChunks.Entity> found = new ArrayList<>();
        for (SavedEntity entity : DisplayLooks.withRiders(entities)) {
            List<BlockDetail> looks = EntityLooks.of(entity, sought, this.paintings.get());
            if (!looks.isEmpty()) {
                double[] id = entity.numbers("UUID");
                found.add(new LiveChunks.Entity(id.length < 4 ? new UUID(0, looks.hashCode()) : new UUID(whole(id[0], id[1]), whole(id[2], id[3])), looks));
            }
        }
        return calm(found);
    }

    private static long whole(double high, double low) {
        return (long) high << Integer.SIZE | (long) low & 0xffffffffL;
    }

    /** All that stand still. */
    @NotNull List<BlockDetail> calm(@NotNull List<LiveChunks.Entity> entities) {
        List<BlockDetail> all = new ArrayList<>();
        for (LiveChunks.Entity entity : entities) {
            if (entity.looks().stream().noneMatch(look -> look.kind().mayMove())) {
                all.addAll(entity.looks());
                continue;
            }
            int look = entity.looks().hashCode();
            Moves now = this.moves.merge(entity.id(), new Moves(look, 0), (before, next) -> new Moves(look, before.look == look ? 0 : before.times + 1));
            if (now.times < MOST_MOVES) {
                all.addAll(entity.looks());
            }
        }
        return all;
    }

    @Override
    public void relax() {
        this.files.relax();
    }

    @Override
    public void close() throws IOException {
        this.files.close();
    }
}
