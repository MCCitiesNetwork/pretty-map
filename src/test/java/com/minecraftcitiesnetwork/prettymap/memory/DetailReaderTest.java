package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.PluginStandIn;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Painting;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Whatever happens while blocks and entities are looked at, nothing that somebody asked for is forgotten, as nobody asks a second time. */
class DetailReaderTest {

    private static final ChunkPlace HERE = new ChunkPlace(3, 4);
    private static final ChunkPlace THERE = new ChunkPlace(5, 6);
    /** More than a reader may take of a tick, in nanoseconds. */
    private static final long LONG = 400_000;

    private final Map<ChunkPlace, Chunk> chunks = new HashMap<>();
    private final World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class}, (self, method, given) -> switch (method.getName()) {
        case "getName" -> "world";
        case "isChunkLoaded" -> this.chunks.containsKey(new ChunkPlace((int) given[0], (int) given[1]));
        case "getChunkAt" -> this.chunks.get(new ChunkPlace((int) given[0], (int) given[1]));
        default -> throw new AssertionError(method);
    });
    private final PluginStandIn server = new PluginStandIn(List.of(this.world));
    private final EntityReader entities = new EntityReader(this.server.plugin(), this.world, Map.of(), null);
    private final DetailReader reader = new DetailReader(this.server.plugin(), this.world, this.entities);

    private static Chunk chunk(Supplier<List<BlockState>> blocks) {
        return StandIn.of(Chunk.class, Map.of("getTileEntities", blocks));
    }

    /** @param whenRead happens when somebody looks at it */
    private static BlockState head(int number, Runnable whenRead) {
        Map<String, Object> steve = new HashMap<>(Map.of("properties", List.of(), "name", "Steve" + number));
        steve.put("uuid", null);
        ResolvableProfile profile = StandIn.of(ResolvableProfile.class, steve);
        return StandIn.of(Skull.class, Map.of("getX", number, "getY", 64, "getZ", 0, "getProfile", (Supplier<?>) () -> {
            whenRead.run();
            return profile;
        }));
    }

    private static void takeLong() {
        for (long end = System.nanoTime() + LONG; System.nanoTime() < end;) {
            Thread.onSpinWait();
        }
    }

    private static List<BlockDetail> heads(int... numbers) {
        return Arrays.stream(numbers).mapToObj(number -> new BlockDetail(number, 64, 0, "player:Steve" + number)).toList();
    }

    @Test
    void whatDoesNotFitIntoATickIsReadInTheNext() {
        this.chunks.put(HERE, chunk(() -> IntStream.range(0, 5).mapToObj(number -> head(number, DetailReaderTest::takeLong)).toList()));
        this.chunks.put(THERE, chunk(() -> List.of(head(7, DetailReaderTest::takeLong))));
        this.reader.ask(HERE);
        this.reader.ask(THERE);
        this.server.tick();
        Assertions.assertTrue(this.reader.take().size() < 2, "that takes more than one tick");
        this.reader.ask(HERE);
        this.reader.ask(THERE);
        this.server.tick(20);
        Assertions.assertEquals(Map.of(HERE, heads(0, 1, 2, 3, 4), THERE, heads(7)), this.reader.take());
        Assertions.assertEquals(List.of(), this.server.takeProblems());
    }

    /** Or the map would take the heads away that still stand there. */
    @Test
    void aChunkThatGoesMeanwhileIsNotTakenForEmpty() {
        this.chunks.put(HERE, chunk(() -> List.of(head(0, () -> {
            takeLong();
            this.chunks.clear();
        }), head(1, () -> { }))));
        this.reader.ask(HERE);
        this.server.tick(5);
        Assertions.assertEquals(Map.of(), this.reader.take());
    }

    @Test
    void oneBlockThatFailsLeavesAllOthers() {
        this.chunks.put(HERE, chunk(() -> List.of(head(0, () -> { }), head(1, () -> {
            throw new IllegalStateException("This head is broken");
        }), head(2, () -> { }))));
        this.reader.ask(HERE);
        this.server.tick(5);
        Assertions.assertEquals(Map.of(HERE, heads(0, 2)), this.reader.take());
        List<String> problems = this.server.takeProblems();
        Assertions.assertTrue(problems.size() == 1 && problems.getFirst().contains("1, 64, 0 in world"), problems.toString());
    }

    @Test
    void oneChunkThatFailsLeavesAllOthers() {
        Set<ChunkPlace> fail = Set.of(HERE, new ChunkPlace(8, 8));
        fail.forEach(place -> this.chunks.put(place, chunk(() -> {
            throw new IllegalStateException("This chunk is broken");
        })));
        this.chunks.put(THERE, chunk(() -> List.of(head(7, () -> { }))));
        this.chunks.keySet().forEach(this.reader::ask);
        this.server.tick(5);
        Assertions.assertEquals(Map.of(THERE, heads(7)), this.reader.take());
        Assertions.assertEquals(2, this.server.takeProblems().size());
    }

    /** It failed again each time, and so nobody came to any other entity of this world any more. */
    @Test
    void oneEntityThatFailsLeavesAllOthers() {
        List<Integer> looked = new ArrayList<>();
        this.entities.seek(Set.of(BlockDetail.Kind.PAINTING));
        this.chunks.put(HERE, hung(painting(0, looked, true), painting(1, looked, false)));
        this.chunks.put(THERE, hung(painting(2, looked, false)));
        this.entities.ask(HERE);
        this.server.tick(5);
        this.entities.ask(THERE);
        this.server.tick(5);
        Assertions.assertEquals(List.of(1, 2), looked);
        Assertions.assertEquals(1, this.server.takeProblems().size());
    }

    private static Chunk hung(Entity... there) {
        return StandIn.of(Chunk.class, Map.of("isEntitiesLoaded", true, "isLoaded", true, "getEntities", there, "getX", HERE.x(), "getZ", HERE.z()));
    }

    private static Painting painting(int number, List<Integer> looked, boolean isBroken) {
        return StandIn.of(Painting.class, Map.of("isValid", true, "isPersistent", true, "isVisibleByDefault", true, "getUniqueId", new UUID(0, number),
                "getPersistentDataContainer", StandIn.of(PersistentDataContainer.class, Map.of("has", false)), "getLocation", new Location(null, 0, 0, 0),
                "getArt", (Supplier<?>) () -> {
                    if (isBroken) {
                        throw new NoClassDefFoundError("Painting");
                    }
                    looked.add(number);
                    return null;
                }));
    }
}
