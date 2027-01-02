package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.Prop;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

/** Displays from the files of the world, and from its memory, to those of the map. */
@Timeout(60)
@Execution(ExecutionMode.CONCURRENT)
class DisplaysOnMapTest {

    private static final long LATER = 1L << 42;
    private static final Set<BlockDetail.Kind> SHOWN = Set.of(BlockDetail.Kind.DISPLAY, BlockDetail.Kind.TEXT);
    private static final List<ChunkPlace> PLACES = List.of(new ChunkPlace(2, 3), new ChunkPlace(3, 3), new ChunkPlace(15, 9), new ChunkPlace(16, 9));

    @TempDir
    private Path folder;
    private final ReadThreads threads = new ReadThreads();
    private final Memory memory = new Memory();
    private HeadSkins skins;
    private BlockShapes shapes;
    private PatchBuilder builder;
    private long clock = LATER;
    private DrawingRules rules = new DrawingRules(50, 5, 400, 0, true, SHOWN);
    private DisplayFiles files;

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
        Files.createDirectories(pack.resolve("font"));
        Files.writeString(pack.resolve("font/default.json"), "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"minecraft:block/full.png\",\"ascent\":7,\"chars\":[\"secrt\"]}]}");
        this.shapes = packs.shapes(packs.open(), List.of());
        this.files = new DisplayFiles(Logger.getLogger("test"));
        this.files.follow(true, packs.open());
        this.builder = new PatchBuilder(this.shapes);
        this.skins = new HeadSkins(this.folder, () -> SkinWebsites.NONE, numbers -> { }, Logger.getLogger("test"));
        Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        for (int i = 0; i < 1024; i++) {
            long[] data = new long[256];
            Arrays.fill(data, 0, 16, 0x1111111111111111L);
            chunks.put(new ChunkPlace(i % 32, i / 32), List.of(new ChunkSection(4, new String[] {"minecraft:air", "minecraft:stone"}, data)));
        }
        TestWorld.write(this.folder.resolve("region"), 100, chunks.keySet(), chunks::get);
    }

    @AfterEach
    void close() {
        this.skins.close();
        this.threads.close();
    }

    private void save(int savedAt, @NotNull Map<ChunkPlace, List<Map<String, Object>>> entities) throws IOException {
        TestWorld.writeEntities(this.folder.resolve("entities"), chunk -> savedAt, entities);
        // So that the map looks at the file again: it may be written twice within the smallest step of its time
        Files.setLastModifiedTime(this.folder.resolve("entities/r.0.0.mca"), FileTime.fromMillis(savedAt * 1000L));
    }

    private static Map<String, Object> display(int id, double x, double y, double z, float yaw, @NotNull String block) {
        return Map.of("id", "minecraft:block_display", "UUID", new int[] {0, 7, 0, id}, "Pos", List.of(x, y, z), "Rotation", List.of(yaw, 0f), "Spigot.ticksLived", 5000,
                "block_state", block);
    }

    private static Map<String, Object> text(int id, double x, double y, double z, @NotNull String text) {
        return Map.of("id", "minecraft:text_display", "UUID", new int[] {0, 7, 0, id}, "Pos", List.of(x, y, z), "Rotation", List.of(0f, 0f), "Spigot.ticksLived", 5000, "text", text);
    }

    /** What the server would say of the same. */
    private static List<LiveChunks.Entity> told(@NotNull List<Map<String, Object>> entities) {
        return entities.stream().map(facts -> new LiveChunks.Entity(new UUID(7, ((int[]) facts.get("UUID"))[3]),
                EntityLooks.of(new SavedEntity(facts, new byte[0]), Set.of(BlockDetail.Kind.values()), Map.of()))).filter(entity -> !entity.looks().isEmpty()).toList();
    }

    private WorldDrawing map(@NotNull String name) throws IOException {
        Files.createDirectories(this.folder.resolve(name));
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), new MapArea(256, 256, 250, 63), WorldKind.LAND),
                this.folder.resolve(name), this.memory, () -> true, new PropFiles(this.folder), this.skins, new BannerFiles(this.folder), new MapPictures(this.folder, null, Logger.getLogger("test")), this.threads, () -> false, Logger.getLogger("test"));
        map.follow(this.rules, 0);
        map.showLooks(this.shapes);
        return map;
    }

    /** What the thread of the map does until nothing happens any more. Returns how often it drew something. */
    private int settle(@NotNull WorldDrawing map) {
        int drawn = 0;
        for (int quiet = 0; quiet < 3; quiet++) {
            this.clock += 100_000;
            map.look(this.clock);
            map.notice(this.clock);
            for (WorldDrawing.Task task = NextTask.of(map, LATER * 2); task != null; task = NextTask.of(map, LATER * 2)) {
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

    /** All props of each piece. Each map has numbers of its own for texts, so what they say stands in their place, and their order does not count. */
    private static Map<String, List<String>> files(@NotNull WorldDrawing map) throws IOException {
        Map<String, List<String>> all = new TreeMap<>();
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            ByteBuffer file = ByteBuffer.wrap(Pack.unzip(map.store().read(state.key(), -1, -1).packed())).order(ByteOrder.LITTLE_ENDIAN);
            int from = 16;
            for (int part = 0; part < 4; part++) {
                int x = state.key().x() * 2 + part % 2;
                int z = state.key().z() * 2 + part / 2;
                List<String> props = new ArrayList<>();
                for (int at = from + 8; at < from + file.getInt(part * 4); at += 56) {
                    int text = Prop.textOf(file.getInt(at + 48));
                    byte[] stand = new byte[56];
                    file.get(at, stand);
                    props.add((at - from - 8) / 56 < file.getInt(from) ? "outside" : "inside");
                    if (text >= 0) {
                        Arrays.fill(stand, 48, 52, (byte) 0);
                        props.set(props.size() - 1, props.getLast() + map.texts().in(x, z, Set.of(text)).get(text));
                    }
                    props.set(props.size() - 1, props.getLast() + Arrays.toString(stand));
                }
                from += file.getInt(part * 4);
                props.sort(null);
                if (!props.isEmpty()) {
                    all.put(x + " " + z, props);
                }
            }
        }
        return all;
    }

    private String names() throws IOException {
        return Files.exists(this.folder.resolve("props.txt")) ? Files.readString(this.folder.resolve("props.txt")) : "";
    }

    @Test
    void anUpdateGivesTheSameAsDrawingAnew() throws IOException {
        Random chance = new Random(11);
        Map<ChunkPlace, List<Map<String, Object>>> now = new HashMap<>();
        PLACES.forEach(chunk -> now.put(chunk, new ArrayList<>()));
        save(100, now);
        WorldDrawing map = map("map");
        settle(map);
        for (int round = 0; round < 12; round++) {
            for (int change = 0; change < 4; change++) {
                ChunkPlace chunk = PLACES.get(chance.nextInt(PLACES.size()));
                List<Map<String, Object>> in = now.get(chunk);
                if (in.size() > 3 && chance.nextBoolean()) {
                    in.remove(chance.nextInt(in.size()));
                } else {
                    if (chance.nextInt(3) == 0) {
                        in.add(text(chance.nextInt(1 << 20), chunk.x() * 16 + chance.nextDouble() * 15.9, 65 + chance.nextInt(9), chunk.z() * 16 + chance.nextDouble() * 15.9, "secret " + chance.nextInt(5)));
                        continue;
                    }
                    in.add(display(chance.nextInt(1 << 20), chunk.x() * 16 + chance.nextDouble() * 15.9, 65 + chance.nextInt(9), chunk.z() * 16 + chance.nextDouble() * 15.9,
                            chance.nextInt(8) * 45, chance.nextBoolean() ? "minecraft:stone" : "minecraft:gold_block"));
                }
                if (chance.nextInt(3) > 0) {
                    this.memory.entities.put(chunk, told(in));
                }
            }
            save((int) (this.clock / 1000) + 200, now);
            settle(map);
            String name = "anew" + round;
            WorldDrawing anew = map(name);
            settle(anew);
            Assertions.assertEquals(files(anew), files(map), "round " + round);
            Assertions.assertFalse(files(map).isEmpty());
            anew.close(this.clock);
            if (round % 4 == 3) {
                map.close(this.clock);
                map = map("map");
                Assertions.assertEquals(0, settle(map), "a start finds all as it was");
            }
        }
    }

    @Test
    void whatIsGoneAfterAMomentIsNeverDrawn() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of(display(1, 40, 66, 50, 0, "minecraft:stone"))));
        WorldDrawing map = map("map");
        settle(map);
        Map<String, List<String>> before = files(map);
        for (int i = 0; i < 20; i++) {
            Map<String, Object> effect = new HashMap<>(display(100 + i, 41, 66 + i, 50, i, "minecraft:gold_block"));
            effect.put("Spigot.ticksLived", 3);
            save((int) (this.clock / 1000) + 200, Map.of(PLACES.getFirst(), List.of(display(1, 40, 66, 50, 0, "minecraft:stone"), effect)));
            Assertions.assertEquals(0, settle(map));
        }
        Assertions.assertEquals(before, files(map));
        Assertions.assertFalse(names().contains("gold_block"));
    }

    @Test
    void whatMovesEachTimeEndsUpLeftOut() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of()));
        WorldDrawing map = map("map");
        settle(map);
        int drawn = 0;
        for (int i = 0; i < 20; i++) {
            save((int) (this.clock / 1000) + 200, Map.of(PLACES.getFirst(), List.of(display(1, 40, 66, 50, i, "minecraft:stone"))));
            drawn += settle(map);
        }
        Assertions.assertTrue(drawn <= 4, "drew " + drawn + " times");
        Assertions.assertEquals(Map.of(), files(map));
    }

    @Test
    void nothingIsStoredOfWhatIsSwitchedOff() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of(display(1, 40, 66, 50, 0, "minecraft:stone"))));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.FRAME));
        WorldDrawing map = map("map");
        settle(map);
        Assertions.assertEquals(Map.of(), files(map));
        Assertions.assertEquals("", names());
        map.follow(new DrawingRules(50, 5, 400, 0, true, SHOWN), 0);
        settle(map);
        Assertions.assertEquals(1, files(map).size());
        map.follow(this.rules, 0);
        settle(map);
        Assertions.assertEquals(Map.of(), files(map));
        map.close(this.clock);
        Set<String> looks = DetailNotes.ofEntities(this.folder.resolve("map")).read(Logger.getLogger("test")).values().stream().flatMap(note -> note.details().stream())
                .map(BlockDetail::look).collect(Collectors.toSet());
        Assertions.assertEquals(Set.of(), looks);
    }

    /** The numbers of all texts in the piece where these tests put them. */
    private static List<Integer> texts(@NotNull WorldDrawing map) throws IOException {
        MapFile file = map.store().read(new PieceStore.Key(PropWriter.LEVEL, 0, 0), -1, -1);
        if (file == null) {
            return List.of();
        }
        ByteBuffer all = ByteBuffer.wrap(Pack.unzip(file.packed())).order(ByteOrder.LITTLE_ENDIAN);
        int length = all.getInt();
        return length == 0 ? List.of() : PropWriter.modelsIn(all.slice(16, length).order(ByteOrder.LITTLE_ENDIAN)).stream().map(Prop::textOf).filter(number -> number >= 0).toList();
    }

    /** All that lies in the folder of the map, with what is packed unpacked. */
    private String allOnDisk() throws IOException {
        StringBuilder all = new StringBuilder(names());
        try (Stream<Path> files = Files.walk(this.folder.resolve("map"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                byte[] bytes = Files.readAllBytes(file);
                all.append(new String(bytes, StandardCharsets.ISO_8859_1));
                if (bytes.length > 2 && bytes[0] == 31 && bytes[1] == -117) {
                    all.append(new String(Pack.unzip(bytes), StandardCharsets.ISO_8859_1));
                }
            }
        }
        DetailNotes.ofEntities(this.folder.resolve("map")).read(Logger.getLogger("test")).values().forEach(note -> all.append(note.details()));
        return all.toString();
    }

    private @Nullable MapFile picture(@NotNull WorldDrawing map, int number) throws IOException {
        return this.files.read(map.store(), 0, 0, List.of(number), this.files.version());
    }

    @Test
    void aTextIsPaintedForWhoeverIsNearAndNeverStored() throws IOException {
        Map<String, Object> high = new HashMap<>(text(3, 41, 70, 50, "secret street"));
        high.put("billboard", "center");
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "secret"), text(2, 42, 66, 50, "secret"), high)));
        WorldDrawing map = map("map");
        settle(map);
        this.files.open(map.store(), map.texts());
        List<Integer> numbers = texts(map);
        Assertions.assertEquals(3, numbers.size());
        Assertions.assertEquals(2, Set.copyOf(numbers).size(), "the same text twice is one picture");
        List<Integer> order = numbers.stream().distinct().toList();
        ByteBuffer both = ByteBuffer.wrap(Pack.unzip(this.files.read(map.store(), 0, 0, order, this.files.version()).packed())).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer first = ByteBuffer.wrap(Pack.unzip(picture(map, order.getFirst()).packed())).order(ByteOrder.LITTLE_ENDIAN);
        Assertions.assertEquals(32 + first.getInt(0) * first.getInt(4) * 4, first.limit());
        Assertions.assertEquals(first, both.slice(0, first.limit()));
        Assertions.assertEquals(Set.of(0, 3), Set.of(both.getInt(8), both.getInt(first.limit() + 8)), "how each turns");
        map.close(this.clock);
        String all = allOnDisk();
        Assertions.assertTrue(all.contains("text:#"));
        for (String word : List.of("secret", "street")) {
            Assertions.assertFalse(all.contains(word), word);
        }
    }

    @Test
    void onlyWhatTheMapShowsCanBeAskedFor() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "secret"))));
        WorldDrawing map = map("map");
        settle(map);
        this.files.open(map.store(), map.texts());
        int number = texts(map).getFirst();
        Assertions.assertNotNull(picture(map, number));
        Assertions.assertNull(picture(map, number ^ 1));
        Assertions.assertNull(this.files.read(map.store(), 1, 0, List.of(number), this.files.version()), "another piece");
        Assertions.assertNull(this.files.read(map.store(), 0, 0, List.of(number), this.files.version() + 1), "letters from before");
        // Saved again with other words, which the map has not noticed: browsers would keep them under the old number
        save(200, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "street"))));
        Assertions.assertNull(picture(map, number));
        settle(map);
        int next = texts(map).getFirst();
        Assertions.assertNotEquals(number, next);
        Assertions.assertNotNull(picture(map, next));
        // What the server says counts before it is saved
        this.memory.entities.put(PLACES.getFirst(), told(List.of(text(1, 40, 66, 50, "tree"))));
        settle(map);
        Assertions.assertNotEquals(next, texts(map).getFirst());
        Assertions.assertNotNull(picture(map, texts(map).getFirst()));
        this.files.follow(false, null);
        Assertions.assertEquals(0, this.files.version());
        Assertions.assertNull(picture(map, texts(map).getFirst()));
    }

    @Test
    void aTextInAClosedRoomNeverLeavesTheServer() throws IOException {
        // Stone up to y 79 in all chunks around, with one empty block at 40 70 50
        long[] data = new long[256];
        Arrays.fill(data, 0x1111111111111111L);
        int at = 6 * 256 + 2 * 16 + 8;
        data[at / 16] &= ~(15L << at % 16 * 4);
        ChunkSection room = new ChunkSection(4, new String[] {"minecraft:air", "minecraft:stone"}, data);
        Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        for (int i = 0; i < 1024; i++) {
            chunks.put(new ChunkPlace(i % 32, i / 32), List.of(room));
        }
        TestWorld.write(this.folder.resolve("region"), 100, chunks.keySet(), chunks::get);
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40.5, 70.2, 50.5, "secret"), text(2, 40.5, 82, 50.5, "street"))));
        WorldDrawing map = map("map");
        settle(map);
        this.files.open(map.store(), map.texts());
        List<Integer> numbers = texts(map);
        Assertions.assertEquals(1, numbers.size(), "only the one in the open");
        int hidden = DetailNotes.ofEntities(this.folder.resolve("map")).read(Logger.getLogger("test")).values().stream().flatMap(note -> note.details().stream())
                .map(detail -> DisplayTexts.numberIn(Standing.of(detail))).filter(number -> !numbers.contains(number)).findFirst().orElseThrow();
        Assertions.assertNotNull(picture(map, numbers.getFirst()));
        Assertions.assertNull(picture(map, hidden), "also when somebody knows its number");
    }

    /** Such as after the server was killed before it saved what it had told. */
    @Test
    void aTextThatIsAnotherOneWithoutALaterSaveIsFoundOnceSomebodyAsks() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "secret"))));
        WorldDrawing map = map("map");
        settle(map);
        this.files.open(map.store(), map.texts());
        int number = texts(map).getFirst();
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "street"))));
        settle(map);
        Assertions.assertEquals(number, texts(map).getFirst(), "nothing says so");
        Assertions.assertNull(picture(map, number));
        settle(map);
        Assertions.assertNotEquals(number, texts(map).getFirst());
        Assertions.assertNotNull(picture(map, texts(map).getFirst()));
    }

    @Test
    void withoutTextsTheMapHearsOfNone() throws IOException {
        save(100, Map.of(PLACES.getFirst(), List.of(text(1, 40, 66, 50, "secret"))));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.DISPLAY));
        WorldDrawing map = map("map");
        settle(map);
        Assertions.assertEquals(Map.of(), files(map));
        map.follow(new DrawingRules(50, 5, 400, 0, true, SHOWN), 0);
        settle(map);
        Assertions.assertEquals(1, texts(map).size());
        map.follow(this.rules, 0);
        settle(map);
        Assertions.assertEquals(Map.of(), files(map));
        map.close(this.clock);
        Assertions.assertFalse(allOnDisk().contains("text:"));
    }
}
