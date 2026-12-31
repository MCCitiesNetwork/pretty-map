package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Paintings and item frames from the files of the world, and from its memory, to those of the map. */
@Timeout(60)
class EntitiesOnMapTest {

    private static final long LATER = 1L << 42;
    private static final ChunkPlace CHUNK = new ChunkPlace(2, 3);
    /** On the floor of stone. */
    private static final Vector3d PLACE = new Vector3d(CHUNK.x() * 16 + 5.5, 65.5, CHUNK.z() * 16 + 6.03125);
    private static final int NUMBERS = 14;
    private static final Map<String, String> PAINTINGS = Map.of("minecraft:match", HangingLooks.modelOf("minecraft:match", 2, 2));
    private static final ItemLook SWORD = new ItemLook("minecraft:diamond_sword", "fixed", 0, -1);

    @TempDir
    private Path folder;
    private final Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
    private final ReadThreads threads = new ReadThreads();
    private final Memory memory = new Memory();
    private HeadSkins skins;
    private BlockShapes shapes;
    private PatchBuilder builder;
    private long clock = LATER;
    private DrawingRules rules = new DrawingRules(50, 5, 400, 0, true, DrawingRules.USUAL.details());

    /** What the server has in memory. */
    private static final class Memory implements LiveChunks {

        private final Map<ChunkPlace, List<Entity>> entities = new HashMap<>();

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return List.of();
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return null;
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return false;
        }

        @Override
        public @NotNull Map<ChunkPlace, List<Entity>> entities() {
            Map<ChunkPlace, List<Entity>> all = Map.copyOf(this.entities);
            this.entities.clear();
            return all;
        }

        @Override
        public @NotNull Map<String, String> paintings() {
            return PAINTINGS;
        }
    }

    @BeforeEach
    void open() throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        for (String name : new String[] {"blockstates", "models", "textures/block"}) {
            Files.createDirectories(pack.resolve(name));
        }
        Files.writeString(pack.resolve("blockstates/stone.json"), "{\"variants\":{\"\":{\"model\":\"cube\"}}}");
        Files.writeString(pack.resolve("models/cube.json"), ("{'textures':{'a':'block/full'},'elements':[{'from':[0,0,0],'to':[16,16,16],'faces':{"
                + "'up':{'texture':'#a'},'down':{'texture':'#a'},'north':{'texture':'#a'},'south':{'texture':'#a'},'west':{'texture':'#a'},'east':{'texture':'#a'}}}]}").replace('\'', '"'));
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "png", pack.resolve("textures/block/full.png").toFile());
        Packs packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test"));
        this.shapes = packs.shapes(packs.open(), List.of());
        this.builder = new PatchBuilder(this.shapes);
        this.skins = new HeadSkins(this.folder, () -> SkinWebsites.NONE, Logger.getLogger("test"));
        build(1);
    }

    @AfterEach
    void close() {
        this.skins.close();
        this.threads.close();
    }

    /** A floor of stone everywhere, so many blocks deep. In the chunk of the test it may be higher. */
    private void build(int layers) throws IOException {
        for (int i = 0; i < 1024; i++) {
            ChunkPlace chunk = new ChunkPlace(i % 32, i / 32);
            long[] data = new long[256];
            Arrays.fill(data, 0, 16 * (chunk.equals(CHUNK) ? layers : 1), 0x1111111111111111L);
            this.chunks.put(chunk, List.of(new ChunkSection(4, new String[] {"minecraft:air", "minecraft:stone"}, data)));
        }
        TestWorld.write(this.folder.resolve("region"), 100 * layers, this.chunks.keySet(), this.chunks::get);
        Files.setLastModifiedTime(this.folder.resolve("region/r.0.0.mca"), FileTime.fromMillis(layers * 5_000_000L));
    }

    /** Saves the chunk of the test with these. */
    @SafeVarargs
    private void save(int savedAt, @NotNull Map<String, Object>... entities) throws IOException {
        TestWorld.writeEntities(this.folder.resolve("entities"), chunk -> savedAt, Map.of(CHUNK, List.of(entities)));
        // So that the map looks at the file again: it may be written twice within the smallest step of its time
        Files.setLastModifiedTime(this.folder.resolve("entities/r.0.0.mca"), FileTime.fromMillis(savedAt * 1000L));
    }

    private static Map<String, Object> painting() {
        return Map.of("id", "minecraft:painting", "UUID", new int[] {1, 2, 3, 4}, "variant", "minecraft:match", "Pos", List.of(PLACE.x + .5, PLACE.y + .5, PLACE.z), "Rotation", List.of(0f, 0f));
    }

    private static Map<String, Object> frame(@NotNull String item) {
        return Map.of("id", "minecraft:item_frame", "UUID", new int[] {5, 6, 7, 8}, "Pos", List.of(PLACE.x, PLACE.y, PLACE.z), "Rotation", List.of(0f, 0f), "Facing", (byte) 3,
                "ItemRotation", (byte) 0, "Item", Map.of("id", item, "count", 1));
    }

    private WorldDrawing map(@NotNull String name) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), new MapArea(128, 128, 60, 63), WorldKind.LAND),
                this.folder.resolve(name), this.memory, () -> true, new PropFiles(this.folder), this.skins, new BannerFiles(this.folder), this.threads, () -> false, Logger.getLogger("test"));
        map.follow(this.rules, 0);
        map.showLooks(this.shapes);
        return map;
    }

    /** What the thread of the map does until nothing happens any more. Returns how often it drew something. */
    private int settle(@NotNull WorldDrawing map) {
        int drawn = 0;
        for (int quiet = 0; quiet < 5; quiet++) {
            this.clock += 100_000;
            map.look(this.clock);
            map.notice(this.clock);
            for (WorldDrawing.Task task = map.next(LATER * 2); task != null; task = map.next(LATER * 2)) {
                Assertions.assertTrue(map.draw(task, this.builder, () -> DrawnLooks.of(this.shapes, 0), false));
                quiet = 0;
                drawn++;
            }
            while (map.lookForDetails(this.clock)) {
                quiet = 0;
            }
        }
        return drawn;
    }

    /** The models of all that stands on the map, and where. */
    private List<String> shown(@NotNull WorldDrawing map) throws IOException {
        List<String> models = Files.exists(this.folder.resolve("props.txt")) ? Files.readAllLines(this.folder.resolve("props.txt")) : List.of();
        List<String> all = new ArrayList<>();
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            ByteBuffer file = ByteBuffer.wrap(Pack.unzip(map.store().read(state.key(), -1, -1).packed())).order(ByteOrder.LITTLE_ENDIAN);
            int[] lengths = {file.getInt(), file.getInt(), file.getInt(), file.getInt()};
            for (int part = 0; part < lengths.length; part++) {
                for (int left = lengths[part] == 0 ? 0 : file.getInt() + file.getInt(); left > 0; left--) {
                    int from = file.position();
                    all.add(models.get(file.getInt(from + 48)).split(" ")[0] + " " + (file.getFloat(from) + (state.key().x() * 2 + part % 2) * 64) + " "
                            + (file.getFloat(from + 4) + PatchBuilder.BOTTOM));
                    file.position(from + NUMBERS * 4);
                }
            }
        }
        all.sort(null);
        return all;
    }

    private boolean isOnDisk(@NotNull String text) throws IOException {
        Path file = this.folder.resolve("map/entities.log");
        if (Files.notExists(file)) {
            return false;
        }
        return DetailNotes.ofEntities(this.folder.resolve("map")).read(Logger.getLogger("test")).values().stream()
                .anyMatch(note -> note.details().stream().anyMatch(detail -> detail.look().startsWith(text)));
    }

    @Test
    void whatHangsInTheFilesShows() throws IOException {
        save(100, painting(), frame("minecraft:diamond_sword"));
        WorldDrawing map = map("map");
        Assertions.assertTrue(settle(map) > 0);
        List<String> all = List.of("#block:minecraft:item_frame[map=false] 37.5 65.5", "#painting:2:2:minecraft:match 38.0 66.0", "minecraft:diamond_sword 37.5 65.5");
        Assertions.assertEquals(all, shown(map));
        map.close(this.clock);
        map = map("map");
        Assertions.assertEquals(0, settle(map), "a start finds all as it was");
        Assertions.assertEquals(all, shown(map));
    }

    @Test
    void whatWasTakenAwayGoes() throws IOException {
        save(100, painting(), frame("minecraft:diamond_sword"));
        WorldDrawing map = map("map");
        settle(map);
        save(200, painting());
        settle(map);
        Assertions.assertEquals(List.of("#painting:2:2:minecraft:match 38.0 66.0"), shown(map));
        // Its chunk has no place in the file any more
        save(300);
        settle(map);
        Assertions.assertEquals(List.of(), shown(map));
    }

    @Test
    void whatIsHungNowShowsAtOnceAndOnlyOnce() throws IOException {
        save(100);
        WorldDrawing map = map("map");
        settle(map);
        this.memory.entities.put(CHUNK, List.of(new LiveChunks.Entity(new UUID(1, 2), HangingLooks.frame(PLACE, "minecraft:item_frame", 3, 0, SWORD))));
        Assertions.assertTrue(settle(map) > 0);
        Assertions.assertEquals(2, shown(map).size());
        save((int) (this.clock / 1000), frame("minecraft:diamond_sword"));
        Assertions.assertEquals(0, settle(map), "its file says the same");
        Assertions.assertEquals(2, shown(map).size());
        // One that was saved before says less
        this.memory.entities.put(CHUNK, List.of());
        settle(map);
        Assertions.assertEquals(List.of(), shown(map));
        save((int) (this.clock / 1000) - 1000, frame("minecraft:diamond_sword"));
        settle(map);
        Assertions.assertEquals(List.of(), shown(map));
    }

    @Test
    void whatIsSwitchedOffLeavesNothing() throws IOException {
        save(100, painting(), frame("minecraft:diamond_sword"));
        WorldDrawing map = map("map");
        settle(map);
        Assertions.assertTrue(isOnDisk(BlockDetail.PAINTING));
        map.follow(new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.FRAME)), 0);
        settle(map);
        Assertions.assertEquals(2, shown(map).size());
        Assertions.assertFalse(isOnDisk(BlockDetail.PAINTING));
        map.follow(this.rules, 0);
        settle(map);
        Assertions.assertEquals(3, shown(map).size(), "and comes back");
    }

    @Test
    void whatNobodyCanSeeIsNotOnTheMap() throws IOException {
        build(8);
        save(100, painting(), frame("minecraft:diamond_sword"));
        WorldDrawing map = map("map");
        settle(map);
        Assertions.assertEquals(List.of(), shown(map), "all of it is within stone");
    }

    @Test
    void filesOfBlocksStayAsTheyAre() throws IOException {
        save(100);
        WorldDrawing map = map("map");
        settle(map);
        List<PieceStore.State> before = map.store().filesOf(0);
        save(200, painting());
        settle(map);
        Assertions.assertEquals(1, shown(map).size());
        Assertions.assertEquals(before, map.store().filesOf(0));
    }

    @Test
    void whatMovesAllTheTimeIsLeftOutUntilItRests() {
        EntityDetails source = new EntityDetails(this.folder.resolve("region"), Map::of);
        UUID id = new UUID(3, 4);
        for (int i = 0; i < 20; i++) {
            Assertions.assertEquals(i < 3 ? 1 : 0, source.calm(List.of(new LiveChunks.Entity(id, moved(i)))).size(), "after " + i);
        }
        Assertions.assertEquals(1, source.calm(List.of(new LiveChunks.Entity(id, moved(19)))).size(), "it stands still");
        List<BlockDetail> frame = HangingLooks.frame(PLACE, null, 3, 0, SWORD);
        for (int i = 0; i < 9; i++) {
            Assertions.assertEquals(1, source.calm(List.of(new LiveChunks.Entity(id, i % 2 == 0 ? frame : HangingLooks.frame(PLACE, null, 3, 1, SWORD)))).size(), "somebody turns it each time");
        }
    }

    private static List<BlockDetail> moved(int by) {
        return List.of(new BlockDetail(1, 2, 3, BlockDetail.DISPLAY + "a none 0.0 -1 " + by + " 0 0 1 0 0 0 1 0 0 0 1"));
    }
}
