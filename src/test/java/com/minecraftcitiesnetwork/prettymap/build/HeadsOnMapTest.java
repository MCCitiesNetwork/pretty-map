package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.PlacedHead;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.HeadSkin;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.HeadBook;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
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

/** Heads of players from the files of the world to those of the map. Skins come from a website on this computer. */
@Timeout(60)
class HeadsOnMapTest {

    private static final long LATER = 1L << 42;
    private static final ChunkPlace CHUNK = new ChunkPlace(2, 3);
    private static final int X = CHUNK.x() * 16 + 5;
    private static final int Z = CHUNK.z() * 16 + 6;
    /** On the floor that {@link #chunk} makes. */
    private static final int Y = 65;
    private static final String KNOWN = PlacedHead.SKIN + "12ab";
    private static final String OTHER = PlacedHead.SKIN + "34cd";
    private static final String UNKNOWN = PlacedHead.SKIN + "dead";
    private static final String STEVE = PlacedHead.PLAYER + "Steve";
    private static final int NUMBERS = 14;

    @TempDir
    private Path folder;
    private final Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
    private final Set<String> asked = ConcurrentHashMap.newKeySet();
    private final ReadThreads threads = new ReadThreads();
    private final Memory memory = new Memory();
    private HttpServer website;
    private HeadSkins skins;
    private BlockShapes shapes;
    private PatchBuilder builder;
    private long clock = LATER;
    private DrawingRules rules = DrawingRules.USUAL;

    /** What the server has in memory. */
    private static final class Memory implements LiveChunks {

        private final Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        private final Map<ChunkPlace, List<PlacedHead>> standing = new HashMap<>();
        private final Set<ChunkPlace> built = new HashSet<>();
        private final Map<ChunkPlace, List<PlacedHead>> answers = new HashMap<>();

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            Set<ChunkPlace> all = Set.copyOf(this.built);
            this.built.clear();
            return all;
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return this.chunks.get(chunk);
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return this.chunks.containsKey(chunk);
        }

        @Override
        public void askForHeads(@NotNull ChunkPlace chunk) {
            this.answers.put(chunk, this.standing.getOrDefault(chunk, List.of()));
        }

        @Override
        public @NotNull Map<ChunkPlace, List<PlacedHead>> heads() {
            Map<ChunkPlace, List<PlacedHead>> all = Map.copyOf(this.answers);
            this.answers.clear();
            return all;
        }

        void build(@NotNull ChunkPlace chunk, @NotNull List<ChunkSection> sections, @NotNull List<PlacedHead> heads) {
            this.chunks.put(chunk, sections);
            this.standing.put(chunk, heads);
            this.built.add(chunk);
        }
    }

    @BeforeEach
    void open() throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        for (String block : new String[] {"stone", "player_head", "player_wall_head"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"), "{\"variants\":{\"\":{\"model\":\"" + (block.equals("stone") ? "cube" : "none") + "\"}}}");
        }
        Files.writeString(pack.resolve("models/none.json"), "{}");
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":[{\"from\":"
                + "[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#a\"},\"down\":{\"texture\":\"#a\"}}}]}");
        Packs packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test"));
        this.shapes = packs.shapes(packs.open(), List.of());
        this.builder = new PatchBuilder(this.shapes);
        this.website = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.website.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            this.asked.add(path);
            byte[] answer = path.equals("/who/Steve") ? "{\"skin\":\"https://textures.minecraft.net/texture/12ab\"}".getBytes(StandardCharsets.UTF_8)
                    : path.equals("/skins/12ab") || path.equals("/skins/34cd") ? skin(path.hashCode()) : null;
            exchange.sendResponseHeaders(answer == null ? 404 : 200, answer == null ? -1 : answer.length);
            if (answer != null) {
                exchange.getResponseBody().write(answer);
            }
            exchange.close();
        });
        this.website.start();
        openSkins();
    }

    private void openSkins() throws IOException {
        String address = "http://127.0.0.1:" + this.website.getAddress().getPort();
        this.skins = new HeadSkins(this.folder, () -> new SkinWebsites(address + "/who/" + SkinWebsites.PLAYER, address + "/skins/" + SkinWebsites.SKIN), Logger.getLogger("test"));
    }

    @AfterEach
    void close() {
        this.website.stop(0);
        this.skins.close();
        this.threads.close();
    }

    private static byte[] skin(int colour) throws IOException {
        BufferedImage picture = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 32 * 16; i++) {
            picture.setRGB(i % 32, i / 32, 0xff000000 | colour);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(picture, "png", out);
        return out.toByteArray();
    }

    /** A floor of stone, and something on it. */
    private static List<ChunkSection> chunk(@Nullable String thing) {
        long[] data = new long[256];
        Arrays.fill(data, 0, 16, 0x1111111111111111L);
        int at = 256 + (Z & 15) * 16 + (X & 15);
        data[at / 16] |= 2L << at % 16 * 4;
        return List.of(new ChunkSection(4, new String[] {"minecraft:air", "minecraft:stone", thing == null ? "minecraft:air" : thing}, data));
    }

    private void save(int savedAt, @Nullable String thing, PlacedHead... heads) throws IOException {
        for (int i = 0; i < 1024; i++) {
            this.chunks.put(new ChunkPlace(i % 32, i / 32), chunk(null));
        }
        this.chunks.put(CHUNK, chunk(thing));
        TestWorld.writeWithHeads(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? savedAt : 100, this.chunks, Map.of(CHUNK, List.of(heads)));
    }

    private static String head(int rotation) {
        return "minecraft:player_head[powered=false,rotation=" + rotation + "]";
    }

    private WorldDrawing map(@NotNull LiveChunks live) throws IOException {
        return map(live, "map");
    }

    private WorldDrawing map(@NotNull LiveChunks live, @NotNull String name) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), new MapArea(128, 128, 60, 63), WorldKind.LAND),
                this.folder.resolve(name), live, () -> true, new PropFiles(this.folder), this.skins, this.threads, () -> false, Logger.getLogger("test"));
        map.follow(this.rules, 0);
        map.showLooks(this.shapes);
        return map;
    }

    /** What the thread of the map does until nothing happens any more. */
    private void settle(@NotNull WorldDrawing map) throws InterruptedException {
        for (int quiet = 0; quiet < 10; quiet++) {
            this.clock += 100_000;
            map.look(this.clock);
            map.notice(this.clock);
            for (WorldDrawing.Task task = map.next(LATER * 2); task != null; task = map.next(LATER * 2)) {
                Assertions.assertTrue(map.draw(task, this.builder, () -> DrawnLooks.of(this.shapes, 0), false));
                quiet = 0;
            }
            while (map.lookForHeads(this.clock)) {
                quiet = 0;
            }
            // However long that takes, as other computers are slower
            if (Stream.of(KNOWN, OTHER, UNKNOWN, STEVE).anyMatch(this.skins::isComing)) {
                quiet = 0;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    /** All heads on the map, by the numbers of their skins: where each is, and where its own north goes. */
    private static Map<Integer, List<Double>> shown(@NotNull WorldDrawing map) throws IOException {
        Map<Integer, List<Double>> all = new TreeMap<>();
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            ByteBuffer file = ByteBuffer.wrap(Pack.unzip(map.store().read(state.key(), -1, -1).packed())).order(ByteOrder.LITTLE_ENDIAN);
            int[] lengths = {file.getInt(), file.getInt(), file.getInt(), file.getInt()};
            for (int part = 0; part < lengths.length; part++) {
                int end = file.position() + lengths[part];
                file.position(file.position() + (lengths[part] == 0 ? 0 : 8));
                while (file.position() < end) {
                    int from = file.position();
                    double x = file.getFloat(from) + (state.key().x() * 2 + part % 2) * 64;
                    double z = file.getFloat(from + 8) + (state.key().z() * 2 + part / 2) * 64;
                    all.put(file.getInt(from + 48) & Integer.MAX_VALUE, List.of(x, file.getFloat(from + 4) + (double) PatchBuilder.BOTTOM, z,
                            Math.rint(file.getFloat(from + 36) * -100) / 100, Math.rint(file.getFloat(from + 44) * -100) / 100));
                    file.position(from + NUMBERS * 4);
                }
            }
        }
        return all;
    }

    private static List<Double> at(double x, double y, double z, double northX, double northZ) {
        return List.of(x, y, z, northX + 0., northZ + 0.);
    }

    @Test
    void aHeadShowsWhereItsBlockStandsAndLooksTheSameWay() throws IOException, InterruptedException {
        save(100, head(0), new PlacedHead(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Map<Integer, List<Double>> shown = shown(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(KNOWN)), shown.keySet());
        Assertions.assertEquals(List.of(X + .5, Y + .25, Z + .5), shown.get(HeadBook.numberOf(KNOWN)).subList(0, 3));
        MapFile skin = this.skins.read(List.of(HeadBook.numberOf(KNOWN)));
        Assertions.assertEquals(HeadSkin.BYTES, Pack.unzip(skin.packed()).length);
    }

    @Test
    void aStartFindsAllAsItWas() throws IOException, InterruptedException {
        save(100, head(3), new PlacedHead(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Map<Integer, List<Double>> before = shown(map);
        Assertions.assertEquals(1, before.size());
        map.close(this.clock);
        this.asked.clear();
        this.skins.close();
        openSkins();
        map = map(LiveChunks.NONE);
        Assertions.assertNull(map.next(LATER * 2), "nothing has to be drawn again");
        settle(map);
        Assertions.assertEquals(before, shown(map));
        Assertions.assertEquals(Set.of(), this.asked);
        map.close(this.clock);
        // Taken away while the map was off
        save(200, null);
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map));
    }

    @Test
    void anotherSkinOnTheSameBlockShowsOnceItIsSaved() throws IOException, InterruptedException {
        save(100, head(3), new PlacedHead(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        save(200, head(3), new PlacedHead(X, Y, Z, OTHER));
        // Files may be written twice within the smallest step of their time
        Files.setLastModifiedTime(this.folder.resolve("region/r.0.0.mca"), FileTime.fromMillis(5_000_000));
        settle(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(OTHER)), shown(map).keySet());
    }

    @Test
    void whatIsPlacedNowShowsBeforeItIsSaved() throws IOException, InterruptedException {
        save(100, null);
        WorldDrawing map = map(this.memory);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map));
        this.memory.build(CHUNK, chunk(head(8)), List.of(new PlacedHead(X, Y, Z, STEVE)));
        settle(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(STEVE)), shown(map).keySet());
        Assertions.assertTrue(this.asked.contains("/who/Steve"));
        this.memory.build(CHUNK, chunk(null), List.of());
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map));
    }

    @Test
    void placedOneByOneTheyMakeTheSameFileAsAllAtOnce() throws IOException, InterruptedException {
        List<ChunkPlace> places = List.of(CHUNK, new ChunkPlace(CHUNK.x() + 1, CHUNK.z()), new ChunkPlace(CHUNK.x(), CHUNK.z() - 1));
        List<String> skins = List.of(OTHER, KNOWN, OTHER);
        save(100, null);
        WorldDrawing map = map(this.memory);
        settle(map);
        Map<ChunkPlace, List<PlacedHead>> heads = new HashMap<>();
        for (int i = 0; i < places.size(); i++) {
            ChunkPlace place = places.get(i);
            heads.put(place, List.of(new PlacedHead(place.x() * 16 + (X & 15), Y, place.z() * 16 + (Z & 15), skins.get(i))));
            this.chunks.put(place, chunk(head(i * 5)));
            this.memory.build(place, this.chunks.get(place), heads.get(place));
            settle(map);
        }
        List<byte[]> built = filesOfProps(map);
        map.close(this.clock);
        TestWorld.writeWithHeads(this.folder.resolve("region"), chunk -> 300, this.chunks, heads);
        WorldDrawing anew = map(LiveChunks.NONE, "anew");
        settle(anew);
        List<byte[]> drawn = filesOfProps(anew);
        Assertions.assertEquals(1, drawn.size());
        Assertions.assertEquals(8 + 3 * NUMBERS * 4, drawn.getFirst().length - 16);
        Assertions.assertEquals(1, built.size());
        Assertions.assertArrayEquals(drawn.getFirst(), built.getFirst());
    }

    private static List<byte[]> filesOfProps(@NotNull WorldDrawing map) throws IOException {
        List<byte[]> all = new ArrayList<>();
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            all.add(Pack.unzip(map.store().read(state.key(), -1, -1).packed()));
        }
        return all;
    }

    @Test
    void withoutItsSkinAHeadStaysAsItWas() throws IOException, InterruptedException {
        save(100, head(0), new PlacedHead(X, Y, Z, UNKNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertTrue(this.asked.contains("/skins/dead"));
        Assertions.assertEquals(Map.of(), shown(map));
    }

    @Test
    void nobodyIsAskedWhenTheOwnerDoesNotWantIt() throws IOException, InterruptedException {
        save(100, head(0), new PlacedHead(X, Y, Z, KNOWN));
        this.rules = new DrawingRules(50, 5, 400, 0, true, false);
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(Set.of(), this.asked);
        Assertions.assertEquals(Map.of(), shown(map));
        map.follow(DrawingRules.USUAL, 0);
        settle(map);
        Assertions.assertEquals(1, shown(map).size());
        map.follow(this.rules, 0);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map), "and they go again with a reload");
    }

    @Test
    void everyHeadLooksWhereItsBlockDoes() {
        // South, west, north and east, as the game has it: with rotation 0 a head looks north
        double[][] north = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int i = 0; i < 4; i++) {
            float[] stand = this.shapes.head(this.shapes.numberOf(head(i * 4)));
            Assertions.assertEquals(at(.5, .25, .5, north[i][0], north[i][1]), looks(stand));
        }
        Map<String, List<Double>> onWalls = Map.of("south", at(.5, .5, .25, 0, 1), "north", at(.5, .5, .75, 0, -1),
                "east", at(.25, .5, .5, 1, 0), "west", at(.75, .5, .5, -1, 0));
        onWalls.forEach((facing, wanted) -> Assertions.assertEquals(wanted,
                looks(this.shapes.head(this.shapes.numberOf("minecraft:player_wall_head[facing=" + facing + ",powered=false]"))), facing));
        Assertions.assertNull(this.shapes.head(this.shapes.numberOf("minecraft:stone")));
    }

    private static List<Double> looks(float[] stand) {
        List<Double> all = new ArrayList<>();
        for (float number : new float[] {stand[0], stand[1], stand[2], -stand[9], -stand[11]}) {
            all.add(Math.rint(number * 100) / 100 + 0.);
        }
        return all;
    }
}
