package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.DetailSource;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.SeenSigns;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.HeadSkin;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.shape.SignPictures;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.BannerBook;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Heads of players, banners and signs from the files of the world to those of the map. Skins come from a website on this computer. */
@Timeout(60)
@Execution(ExecutionMode.CONCURRENT)
class DetailsOnMapTest {

    private static final long LATER = 1L << 42;
    private static final ChunkPlace CHUNK = new ChunkPlace(2, 3);
    private static final int X = CHUNK.x() * 16 + 5;
    private static final int Z = CHUNK.z() * 16 + 6;
    /** On the floor that {@link #chunk} makes. */
    private static final int Y = 65;
    private static final String KNOWN = BlockDetail.SKIN + "12ab";
    private static final String OTHER = BlockDetail.SKIN + "34cd";
    private static final String UNKNOWN = BlockDetail.SKIN + "dead";
    private static final String STEVE = BlockDetail.PLAYER + "Steve";
    private static final int NUMBERS = 14;
    private static final DrawingRules WITHOUT_SIGNS = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD, BlockDetail.Kind.BANNER));
    private static final DrawingRules WITH_SIGNS = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.values()));
    private static final String TEXT = BlockDetail.SIGN + "red*\nPrivate\n12\fblack\nback";
    private static final String PATTERNS = BlockDetail.BANNER + "red=creeper light_blue=border";

    @TempDir
    private Path folder;
    private final Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
    private final Set<String> asked = ConcurrentHashMap.newKeySet();
    /** The website waits with {@link #OTHER} until this is open. */
    private CountDownLatch gate = new CountDownLatch(0);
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
        private final Map<ChunkPlace, List<BlockDetail>> standing = new HashMap<>();
        private final Set<ChunkPlace> built = new HashSet<>();
        private final Map<ChunkPlace, List<BlockDetail>> answers = new HashMap<>();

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
        public void askForDetails(@NotNull ChunkPlace chunk) {
            this.answers.put(chunk, this.standing.getOrDefault(chunk, List.of()));
        }

        @Override
        public @NotNull Map<ChunkPlace, List<BlockDetail>> details() {
            Map<ChunkPlace, List<BlockDetail>> all = Map.copyOf(this.answers);
            this.answers.clear();
            return all;
        }

        void build(@NotNull ChunkPlace chunk, @NotNull List<ChunkSection> sections, @NotNull List<BlockDetail> heads) {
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
        for (String block : new String[] {"stone", "player_head", "player_wall_head", "white_banner", "lime_wall_banner", "oak_sign", "oak_wall_hanging_sign"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"), "{\"variants\":{\"\":{\"model\":\"" + (block.equals("stone") ? "cube" : "none") + "\"}}}");
        }
        Files.writeString(pack.resolve("models/none.json"), "{}");
        Files.writeString(pack.resolve("models/cube.json"), ("{'textures':{'a':'block/full'},'elements':[{'from':[0,0,0],'to':[16,16,16],'faces':{"
                + "'up':{'texture':'#a'},'down':{'texture':'#a'},'north':{'texture':'#a'},'south':{'texture':'#a'},'west':{'texture':'#a'},'east':{'texture':'#a'}}}]}").replace('\'', '"'));
        Files.createDirectories(pack.resolve("textures/block"));
        BufferedImage full = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(full, "png", pack.resolve("textures/block/full.png").toFile());
        // Two letters that look alike are enough: signs with more or fewer of them are other pictures
        Files.createDirectories(pack.resolve("font"));
        Files.writeString(pack.resolve("font/default.json"), "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"minecraft:block/letters.png\",\"ascent\":7,\"chars\":[\"et\"]}]}");
        ImageIO.write(new BufferedImage(16, 8, BufferedImage.TYPE_INT_RGB), "png", pack.resolve("textures/block/letters.png").toFile());
        Packs packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test"));
        this.shapes = packs.shapes(packs.open(), List.of());
        this.builder = new PatchBuilder(this.shapes);
        this.website = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.website.setExecutor(Thread::startVirtualThread);
        this.website.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            this.asked.add(path);
            if (path.equals("/skins/34cd")) {
                Assertions.assertDoesNotThrow(() -> this.gate.await());
            }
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
        this.skins = new HeadSkins(this.folder, () -> new SkinWebsites(address + "/who/" + SkinWebsites.PLAYER, address + "/skins/" + SkinWebsites.SKIN), numbers -> { }, Logger.getLogger("test"));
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

    private void save(int savedAt, @Nullable String thing, BlockDetail... heads) throws IOException {
        for (int i = 0; i < 1024; i++) {
            this.chunks.put(new ChunkPlace(i % 32, i / 32), chunk(null));
        }
        this.chunks.put(CHUNK, chunk(thing));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? savedAt : 100, this.chunks, Map.of(CHUNK, List.of(heads)));
    }

    /** So that the map looks at the file again: it may be written twice within the smallest step of its time. */
    private void touch(int seconds) throws IOException {
        Files.setLastModifiedTime(this.folder.resolve("region/r.0.0.mca"), FileTime.fromMillis(seconds * 1000L));
    }

    private static String head(int rotation) {
        return "minecraft:player_head[powered=false,rotation=" + rotation + "]";
    }

    private WorldDrawing map(@NotNull LiveChunks live) throws IOException {
        return map(live, "map");
    }

    private WorldDrawing map(@NotNull LiveChunks live, @NotNull String name) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), new MapArea(128, 128, 60, 63), WorldKind.LAND),
                this.folder.resolve(name), live, () -> true, new PropFiles(this.folder), this.skins, new BannerFiles(this.folder), new MapPictures(this.folder, null, Logger.getLogger("test")), this.threads, () -> false, Logger.getLogger("test"));
        map.follow(this.rules, 0);
        map.showLooks(this.shapes);
        return map;
    }

    /** What the thread of the map does until nothing happens any more. */
    private void settle(@NotNull WorldDrawing map) throws InterruptedException {
        for (int quiet = 0; quiet < 10; quiet++) {
            if (step(map)) {
                quiet = 0;
            }
            // However long that takes, as other computers are slower
            if (Stream.of(KNOWN, OTHER, UNKNOWN, STEVE).anyMatch(this.skins::isComing)) {
                quiet = 0;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    /** Returns whether there was anything to do. */
    private boolean step(@NotNull WorldDrawing map) {
        boolean isBusy = false;
        this.clock += 100_000;
        map.look(this.clock);
        map.notice(this.clock);
        for (WorldDrawing.Task task = NextTask.of(map, LATER * 2); task != null; task = NextTask.of(map, LATER * 2)) {
            Assertions.assertTrue(map.draw(task, this.builder, () -> DrawnLooks.of(this.shapes, 0), false));
            isBusy = true;
        }
        while (map.lookForDetails(this.clock)) {
            isBusy = true;
        }
        return isBusy;
    }

    /** All heads on the map, by the numbers of their skins: where each is, and where its own north goes. */
    private static Map<Integer, List<Double>> shown(@NotNull WorldDrawing map) throws IOException {
        Map<Integer, List<Double>> all = new TreeMap<>();
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            ByteBuffer file = ByteBuffer.wrap(Pack.unzip(map.store().read(state.key(), -1, -1).packed())).order(ByteOrder.LITTLE_ENDIAN);
            int[] lengths = {file.getInt(), file.getInt(), file.getInt(), file.getInt()};
            int end = file.position();
            for (int part = 0; part < lengths.length; part++) {
                file.position(end);
                end += lengths[part];
                // Signs stand behind them
                for (int left = lengths[part] == 0 ? 0 : file.getInt() + file.getInt(); left > 0; left--) {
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
        save(100, head(0), new BlockDetail(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Map<Integer, List<Double>> shown = shown(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(KNOWN)), shown.keySet());
        Assertions.assertEquals(List.of(X + .5, Y + .25, Z + .5), shown.get(HeadBook.numberOf(KNOWN)).subList(0, 3));
        MapFile skin = this.skins.read(List.of(HeadBook.numberOf(KNOWN)));
        Assertions.assertEquals(HeadSkin.BYTES, Pack.unzip(skin.packed()).length);
    }

    @Test
    void aSkinThatComesLaterDrawsNothingAgain() throws IOException, InterruptedException {
        this.gate = new CountDownLatch(1);
        save(100, head(0), new BlockDetail(X, Y, Z, OTHER));
        WorldDrawing map = map(LiveChunks.NONE);
        for (int i = 0; i < 5; i++) {
            step(map);
        }
        Assertions.assertTrue(this.skins.isComing(OTHER));
        Assertions.assertEquals(Set.of(HeadBook.numberOf(OTHER)), shown(map).keySet(), "pages know where it stands before they can see it");
        int drawn = map.store().version();
        this.gate.countDown();
        settle(map);
        Assertions.assertFalse(this.skins.isComing(OTHER));
        Assertions.assertEquals(drawn, map.store().version());
    }

    @Test
    void aStartFindsAllAsItWas() throws IOException, InterruptedException {
        save(100, head(3), new BlockDetail(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Map<Integer, List<Double>> before = shown(map);
        Assertions.assertEquals(1, before.size());
        map.close(this.clock);
        this.asked.clear();
        this.skins.close();
        openSkins();
        map = map(LiveChunks.NONE);
        Assertions.assertNull(NextTask.of(map, LATER * 2), "nothing has to be drawn again");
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
    void whatTheServerLostWhenItWasKilledGoes() throws IOException, InterruptedException {
        String block = "minecraft:white_banner[rotation=4]";
        save(100, block, new BlockDetail(X, Y, Z, PATTERNS));
        WorldDrawing map = map(this.memory);
        settle(map);
        Map<Integer, List<Double>> before = shown(map);
        this.memory.standing.put(CHUNK, List.of(new BlockDetail(X, Y, Z, BlockDetail.BANNER + "red=cross")));
        this.memory.askForDetails(CHUNK);
        settle(map);
        Map<Integer, List<Double>> now = shown(map);
        Assertions.assertNotEquals(before, now);
        map.close(this.clock);
        // The server goes on, and only the plugin is loaded anew
        map = map(this.memory);
        settle(map);
        Assertions.assertEquals(now, shown(map));
        map.close(this.clock);
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(before, shown(map));
        map.close(this.clock);
        map = map(LiveChunks.NONE);
        Assertions.assertNull(NextTask.of(map, LATER * 2), "that was all");
    }

    /** Writes down which chunks somebody asked for. */
    private record Reads(@NotNull RegionFolder world, @NotNull Set<ChunkPlace> chunks) implements DetailSource {

        @Override
        public @NotNull Path file(int regionX, int regionZ) {
            return this.world.file(regionX, regionZ);
        }

        @Override
        public int @Nullable [] savedAt(int regionX, int regionZ) throws IOException {
            return this.world.savedAt(regionX, regionZ);
        }

        @Override
        public @Nullable List<BlockDetail> details(int chunkX, int chunkZ, @NotNull Set<BlockDetail.Kind> sought) throws IOException {
            this.chunks.add(new ChunkPlace(chunkX, chunkZ));
            return this.world.details(chunkX, chunkZ, sought);
        }

        @Override
        public void relax() {
            this.world.relax();
        }

        @Override
        public void close() throws IOException {
            this.world.close();
        }
    }

    /** What a start reads, and what is known after it. */
    private Set<ChunkPlace> start(@NotNull Map<ChunkPlace, List<BlockDetail>> told, @NotNull Set<ChunkPlace> known) throws IOException {
        List<ChunkLedger.Place> patches = List.of(new ChunkLedger.Place(0, 0), new ChunkLedger.Place(2, 0));
        Reads reads = new Reads(new RegionFolder(this.folder.resolve("region")), new HashSet<>());
        WorldDetails details = new WorldDetails(this.folder.resolve("region"), reads, DetailNotes.ofBlocks(this.folder), patches, this.skins,
                new MapPictures(this.folder, null, Logger.getLogger("test")), Logger.getLogger("test"));
        details.seek(Set.of(BlockDetail.Kind.BANNER));
        long now = 1_000_000;
        boolean isLooking = true;
        while (isLooking) {
            isLooking = details.goOn(now);
        }
        details.hear(told, now);
        details.close(now);
        Assertions.assertEquals(known, Set.copyOf(details.chunks()));
        return reads.chunks;
    }

    private static @NotNull Map<ChunkPlace, List<BlockDetail>> banners(@NotNull String patterns, ChunkPlace... chunks) {
        return Stream.of(chunks).collect(Collectors.toMap(chunk -> chunk, chunk -> List.of(new BlockDetail(chunk.x() * 16, Y, chunk.z() * 16, BlockDetail.BANNER + patterns))));
    }

    @Test
    void aStartReadsAgainOnlyWhatTheServerMayHaveLost() throws IOException {
        ChunkPlace saved = new ChunkPlace(1, 1);
        ChunkPlace lost = new ChunkPlace(2, 1);
        ChunkPlace removed = new ChunkPlace(3, 1);
        ChunkPlace newest = new ChunkPlace(4, 1);
        // In a region that has a file, and in one that has none
        ChunkPlace never = new ChunkPlace(5, 1);
        ChunkPlace nowhere = new ChunkPlace(33, 1);
        for (ChunkPlace chunk : List.of(saved, lost, removed, newest)) {
            this.chunks.put(chunk, chunk("minecraft:white_banner[rotation=4]"));
        }
        Map<ChunkPlace, List<BlockDetail>> before = banners("red=creeper", saved, lost, removed);
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(newest) ? 100 : 50, this.chunks, before);
        Map<ChunkPlace, List<BlockDetail>> told = new HashMap<>(banners("red=cross", saved, lost, never, nowhere));
        told.put(removed, List.of());
        Assertions.assertEquals(Set.of(saved, lost, removed, newest), start(told, Set.of(saved, lost, never, nowhere)));
        // Only one of them was saved after that, as when the server is killed
        Map<ChunkPlace, List<BlockDetail>> after = new HashMap<>(before);
        after.putAll(banners("red=cross", saved));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(saved) ? 1005 : chunk.equals(newest) ? 100 : 50, this.chunks, after);
        Assertions.assertEquals(Set.of(saved, lost, removed, newest), start(Map.of(), Set.of(saved, lost, removed)));
        Assertions.assertEquals(Set.of(saved), start(told, Set.of(saved, lost, never, nowhere)), "each start reads what was saved last");
        // This time the server has stopped as it should, a few seconds later
        this.chunks.put(never, chunk("minecraft:white_banner[rotation=4]"));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(newest) ? 100 : 1006, this.chunks, banners("red=cross", saved, lost, never));
        Assertions.assertEquals(Set.of(saved, lost, removed, never), start(Map.of(), Set.of(saved, lost, never)));
    }

    /** Somebody breaks a banner before its region was looked through, and the server loses that. */
    @ParameterizedTest
    @ValueSource(longs = {50_999, 60_000})
    void whatWasToldBeforeItsFileWasReadIsReadAfterAKill(long toldAt) throws IOException {
        this.chunks.put(CHUNK, chunk("minecraft:white_banner[rotation=4]"));
        // Each start reads what was saved last
        this.chunks.put(new ChunkPlace(4, 1), chunk(null));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 50 : 100, this.chunks, banners("red=creeper", CHUNK));
        for (boolean isTold : new boolean[] {true, false}) {
            WorldDetails details = manyRegions(1);
            if (isTold) {
                details.hear(Map.of(CHUNK, List.of()), toldAt);
            }
            boolean isLooking = true;
            while (isLooking) {
                isLooking = details.goOn(1_000_000);
            }
            Assertions.assertEquals(isTold ? Set.of() : Set.of(CHUNK), Set.copyOf(details.chunks()));
            details.close(1_000_000);
        }
    }

    private WorldDetails manyRegions(int count) throws IOException {
        List<ChunkLedger.Place> patches = IntStream.range(0, count).mapToObj(i -> new ChunkLedger.Place(i * 2, 0)).toList();
        WorldDetails details = new WorldDetails(this.folder.resolve("region"), new RegionFolder(this.folder.resolve("region")), DetailNotes.ofBlocks(this.folder), patches, this.skins,
                new MapPictures(this.folder, null, Logger.getLogger("test")), Logger.getLogger("test"));
        details.seek(Set.of(BlockDetail.Kind.BANNER, BlockDetail.Kind.HEAD));
        return details;
    }

    @Test
    void whatIsKnownOfManyRegionsIsUnpackedWhenItIsNeeded() throws IOException {
        int count = 50;
        Set<BlockDetail.Kind> shown = Set.of(BlockDetail.Kind.BANNER);
        ChunkPlace[] chunks = IntStream.range(0, count).mapToObj(i -> new ChunkPlace(i * 32 + 3, 2)).toArray(ChunkPlace[]::new);
        Map<ChunkPlace, List<BlockDetail>> known = new HashMap<>(banners("red=creeper", chunks));
        WorldDetails details = manyRegions(count);
        details.hear(known, 0);
        for (int round = 1; round < 4; round++) {
            known.forEach((chunk, all) -> Assertions.assertEquals(all, details.in(chunk, shown)));
            // Some change before they are noted, and some after that
            Map<ChunkPlace, List<BlockDetail>> news = new HashMap<>(banners("blue=cross", chunks[round], chunks[count - round]));
            news.put(chunks[20 + round], List.of());
            details.hear(news, round);
            known.putAll(news);
            details.save(round);
            details.relax();
        }
        Assertions.assertEquals(List.of(), details.in(new ChunkPlace(-1, 0), shown), "outside the map");
        details.close(9);
        WorldDetails again = manyRegions(count);
        known.values().removeIf(List::isEmpty);
        Assertions.assertEquals(count - 3, known.size());
        Assertions.assertEquals(known.keySet(), Set.copyOf(again.chunks()));
        known.forEach((chunk, all) -> Assertions.assertEquals(all, again.in(chunk, shown)));
        // Nobody wants them any more
        again.seek(Set.of(BlockDetail.Kind.HEAD));
        again.close(10);
        Assertions.assertEquals(List.of(), List.copyOf(manyRegions(count).chunks()));
    }

    /** Memory is given back while there is nothing to draw, which can be sooner than the next save. */
    @Test
    void whatIsNotNotedYetStaysWhenMemoryIsGivenBack() throws IOException {
        Map<ChunkPlace, List<BlockDetail>> told = banners("red=creeper", new ChunkPlace(3, 2));
        WorldDetails details = manyRegions(2);
        details.hear(told, 0);
        details.relax();
        Assertions.assertEquals(told.get(new ChunkPlace(3, 2)), details.in(new ChunkPlace(3, 2), Set.of(BlockDetail.Kind.BANNER)));
        details.close(1);
        Assertions.assertEquals(told.keySet(), Set.copyOf(manyRegions(2).chunks()));
    }

    @Test
    void anotherSkinOnTheSameBlockShowsOnceItIsSaved() throws IOException, InterruptedException {
        save(100, head(3), new BlockDetail(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        save(200, head(3), new BlockDetail(X, Y, Z, OTHER));
        touch(5000);
        settle(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(OTHER)), shown(map).keySet());
    }

    @Test
    void whatIsPlacedNowShowsBeforeItIsSaved() throws IOException, InterruptedException {
        save(100, null);
        WorldDrawing map = map(this.memory);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map));
        this.memory.build(CHUNK, chunk(head(8)), List.of(new BlockDetail(X, Y, Z, STEVE)));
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
        List<String> looks = List.of(OTHER, PATTERNS, KNOWN);
        save(100, null);
        WorldDrawing map = map(this.memory);
        settle(map);
        Map<ChunkPlace, List<BlockDetail>> details = new HashMap<>();
        for (int i = 0; i < places.size(); i++) {
            ChunkPlace place = places.get(i);
            details.put(place, List.of(new BlockDetail(place.x() * 16 + (X & 15), Y, place.z() * 16 + (Z & 15), looks.get(i))));
            this.chunks.put(place, chunk(i == 1 ? "minecraft:white_banner[rotation=9]" : head(i * 5)));
            this.memory.build(place, this.chunks.get(place), details.get(place));
            settle(map);
        }
        List<byte[]> built = filesOfProps(map);
        map.close(this.clock);
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 300, this.chunks, details);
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
    void aSkinThatNobodyHasIsEmptyForPages() throws IOException, InterruptedException {
        save(100, head(0), new BlockDetail(X, Y, Z, UNKNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertTrue(this.asked.contains("/skins/dead"));
        Assertions.assertEquals(Set.of(HeadBook.numberOf(UNKNOWN)), shown(map).keySet());
        MapFile skin = this.skins.read(List.of(HeadBook.numberOf(UNKNOWN)));
        Assertions.assertFalse(skin.isFixed());
        Assertions.assertArrayEquals(new byte[HeadSkin.BYTES], Pack.unzip(skin.packed()));
    }

    @Test
    void nobodyIsAskedWhenTheOwnerDoesNotWantIt() throws IOException, InterruptedException {
        save(100, head(0), new BlockDetail(X, Y, Z, KNOWN));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.BANNER));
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

    private int banner(@NotNull String design) throws IOException {
        List<String> all = new ArrayList<>();
        new BannerBook(this.folder.resolve("banners.log"), all::add);
        Assertions.assertTrue(all.contains(design), design + " in " + all);
        return 1 << 30 | all.indexOf(design);
    }

    @Test
    void aBannerShowsItsPatternsOnTheClothOfItsBlock() throws IOException, InterruptedException {
        save(100, "minecraft:white_banner[rotation=4]", new BlockDetail(X, Y, Z, PATTERNS));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        // Turned to the west, a little in front of its pole
        Assertions.assertEquals(Map.of(banner("white red=creeper light_blue=border"), at(X + .5 - 1 / 16., Y + 1, Z + .5, 1, 0)), rounded(shown(map)));
        Assertions.assertEquals(Set.of(), this.asked);
        save(200, "minecraft:lime_wall_banner[facing=south]", new BlockDetail(X, Y, Z, PATTERNS));
        touch(5000);
        settle(map);
        Assertions.assertEquals(Map.of(banner("lime red=creeper light_blue=border"), at(X + .5, Y + .0208, Z + .125, 0, -1)), rounded(shown(map)));
        save(300, "minecraft:lime_wall_banner[facing=south]");
        touch(6000);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map), "without patterns its block says all");
        save(400, head(3), new BlockDetail(X, Y, Z, PATTERNS));
        touch(7000);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map), "what is told of a banner does not count for a head that stands there now");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void newLandIsDrawnWithAllThatStandsThere(boolean isReadAhead) throws IOException {
        save(100, "minecraft:white_banner[rotation=4]", new BlockDetail(X, Y, Z, PATTERNS));
        WorldDrawing map = map(LiveChunks.NONE);
        map.look(this.clock);
        map.notice(this.clock);
        Assertions.assertTrue(map.draw(NextTask.of(map, LATER * 2), this.builder, () -> DrawnLooks.of(this.shapes, 0), isReadAhead));
        Assertions.assertEquals(1, shown(map).size());
        map.notice(this.clock += 100_000);
        Assertions.assertNull(NextTask.of(map, LATER * 2), "nothing is drawn twice");
        // Nobody has looked through the file yet, and only what was saved after the drawing is news
        save((int) (System.currentTimeMillis() / 1000) + 10, "minecraft:white_banner[rotation=4]", new BlockDetail(X, Y, Z, BlockDetail.BANNER + "red=creeper"));
        boolean isLooking = true;
        while (isLooking) {
            isLooking = map.lookForDetails(this.clock);
        }
        map.close(this.clock);
        Assertions.assertEquals(Set.of(BlockDetail.BANNER + "red=creeper"), noted("map"));
    }

    private static Map<Integer, List<Double>> rounded(@NotNull Map<Integer, List<Double>> shown) {
        shown.replaceAll((number, place) -> place.stream().map(part -> Math.rint(part * 1e4) / 1e4 + 0.).toList());
        return shown;
    }

    @Test
    void theOwnerCanHaveHeadsWithoutBanners() throws IOException, InterruptedException {
        save(100, "minecraft:white_banner[rotation=4]", new BlockDetail(X, Y, Z, PATTERNS));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(Map.of(), shown(map));
        Assertions.assertTrue(Files.notExists(this.folder.resolve("banners.log")));
        map.follow(DrawingRules.USUAL, 0);
        settle(map);
        Assertions.assertEquals(1, shown(map).size());
    }

    /** All that is noted, however it was packed. */
    private Set<String> noted(@NotNull String name) throws IOException {
        Set<String> looks = new HashSet<>();
        DetailNotes.ofBlocks(this.folder.resolve(name)).read(Logger.getLogger("test")).values().forEach(note -> note.details().forEach(detail -> looks.add(detail.look())));
        return looks;
    }

    @Test
    void whatTheOwnerDoesNotWantIsNotNotedAndGoesOnceItIsSwitchedOff() throws IOException, InterruptedException {
        ChunkPlace other = new ChunkPlace(CHUNK.x() + 1, CHUNK.z());
        save(100, head(3));
        this.chunks.put(other, chunk("minecraft:white_banner[rotation=4]"));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 100, this.chunks, Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, KNOWN)),
                other, List.of(new BlockDetail(X + 16, Y, Z, PATTERNS))));
        DrawingRules heads = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD));
        DrawingRules nothing = new DrawingRules(50, 5, 400, 0, true, Set.of());
        this.rules = nothing;
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        map.close(this.clock);
        Assertions.assertTrue(Files.notExists(this.folder.resolve("map/details.log")) || Files.size(this.folder.resolve("map/details.log")) == 0);
        this.rules = heads;
        map = map(LiveChunks.NONE);
        settle(map);
        map.close(this.clock);
        Assertions.assertEquals(Set.of(KNOWN), noted("map"));
        this.rules = DrawingRules.USUAL;
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(2, shown(map).size());
        Assertions.assertEquals(Set.of(KNOWN, PATTERNS), noted("map"));
        // Without its head, but saved so long ago that nobody has to look at it again
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 50 : 100, this.chunks, Map.of());
        touch(5000);
        map.follow(heads, 0);
        settle(map);
        Assertions.assertEquals(Set.of(KNOWN), noted("map"));
        ByteBuffer file = ByteBuffer.wrap(Files.readAllBytes(this.folder.resolve("map/details.log")));
        Assertions.assertEquals(file.limit(), 16 + file.getInt(8), "nothing is left in notes from before in the same file");
        Assertions.assertEquals(Set.of(HeadBook.numberOf(KNOWN)), shown(map).keySet());
        int[] notes = new int[1];
        DetailNotes.ofBlocks(this.folder.resolve("map")).read(Logger.getLogger("test")).values().forEach(note -> notes[0] = note.readAt());
        Assertions.assertEquals(100, notes[0], "what is known of heads stays, and nobody reads all of it again");
        map.close(this.clock);
        this.rules = nothing;
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(Set.of(), noted("map"), "also when it was switched off while the server was down");
        Assertions.assertEquals(Map.of(), shown(map));
    }

    @Test
    void whatTheServerTellsWhileItIsNotWantedDoesNotCount() throws IOException, InterruptedException {
        save(100, null);
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD));
        WorldDrawing map = map(this.memory);
        settle(map);
        this.memory.build(CHUNK, chunk(head(8)), List.of(new BlockDetail(X, Y, Z, KNOWN), new BlockDetail(X + 1, Y, Z, PATTERNS)));
        settle(map);
        map.save(this.clock);
        Assertions.assertEquals(Set.of(KNOWN), noted("map"));
        map.follow(DrawingRules.USUAL, 0);
        Assertions.assertEquals(Set.of(CHUNK), this.memory.answers.keySet(), "it is asked again, as it was asked for less before");
        settle(map);
        Assertions.assertEquals(Set.of(KNOWN, PATTERNS), noted("map"));
    }

    @Test
    void aFileOfPropsThatIsGoneIsMadeAgain() throws IOException, InterruptedException {
        save(100, head(3), new BlockDetail(X, Y, Z, KNOWN));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Map<Integer, List<Double>> before = shown(map);
        Assertions.assertEquals(1, before.size());
        map.close(this.clock);
        Files.delete(this.folder.resolve("map/props.log"));
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(before, shown(map));
    }

    @Test
    void notesOfHeadsAloneAreKeptAndBannersFound() throws IOException, InterruptedException {
        save(100, head(3));
        ChunkPlace other = new ChunkPlace(CHUNK.x() + 1, CHUNK.z());
        this.chunks.put(other, chunk("minecraft:white_banner[rotation=4]"));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 200 : 100, this.chunks, Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, KNOWN)),
                other, List.of(new BlockDetail(X + 16, Y, Z, PATTERNS))));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(Set.of(HeadBook.numberOf(KNOWN)), shown(map).keySet());
        map.close(this.clock);
        this.rules = DrawingRules.USUAL;
        long[] versions = map.store().filesOf(0).stream().mapToLong(PieceStore.State::version).sorted().toArray();
        // As an older version of the map left them: it noted only which part of the region was on the map, here the first quarter
        Path notes = this.folder.resolve("map/details.log");
        DetailNotes now = DetailNotes.ofBlocks(this.folder.resolve("map"));
        Map<ChunkPlace, DetailNotes.Note> old = new HashMap<>();
        now.read(Logger.getLogger("test")).forEach((region, note) -> old.put(region, new DetailNotes.Note(1, note.readAt(),
                note.details().stream().filter(detail -> detail.kind() == BlockDetail.Kind.HEAD).toList())));
        now.write(old);
        Files.move(notes, this.folder.resolve("map/heads.log"));
        this.rules = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 50 : 200, this.chunks, Map.of(other, List.of(new BlockDetail(X + 16, Y, Z, PATTERNS))));
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(1, shown(map).size(), "for heads alone nobody reads again what was read before");
        map.close(this.clock);
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 200 : 100, this.chunks, Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, KNOWN)),
                other, List.of(new BlockDetail(X + 16, Y, Z, PATTERNS))));
        this.rules = DrawingRules.USUAL;
        map = map(LiveChunks.NONE);
        Assertions.assertNull(NextTask.of(map, LATER * 2), "the head has not gone meanwhile");
        settle(map);
        Assertions.assertEquals(2, shown(map).size());
        Assertions.assertArrayEquals(versions, map.store().filesOf(0).stream().mapToLong(PieceStore.State::version).sorted().toArray());
        Assertions.assertFalse(Files.exists(this.folder.resolve("map/heads.log")));
    }

    /** The signs in the piece around {@link #CHUNK}, or null when there are none. */
    private static @Nullable SeenSigns signs(@NotNull WorldDrawing map) throws IOException {
        for (PieceStore.State state : map.store().filesOf(PropWriter.LEVEL)) {
            ByteBuffer file = ByteBuffer.wrap(Pack.unzip(map.store().read(state.key(), -1, -1).packed())).order(ByteOrder.LITTLE_ENDIAN);
            return SeenSigns.read(file.slice(16, file.getInt(0)));
        }
        return null;
    }

    private boolean isOnDisk(@NotNull String text) throws IOException {
        List<String> all = new ArrayList<>();
        DetailNotes.ofBlocks(this.folder.resolve("map")).read(Logger.getLogger("test")).values().forEach(note -> note.details().forEach(detail -> all.add(detail.look())));
        return all.stream().anyMatch(look -> look.contains(text));
    }

    @Test
    void signsAreReadOnlyForAnOwnerWhoWantsThem() throws IOException, InterruptedException {
        ChunkPlace other = new ChunkPlace(CHUNK.x() - 1, CHUNK.z() - 1);
        save(100, "minecraft:oak_sign[rotation=4,waterlogged=false]");
        this.chunks.put(other, chunk(head(3)));
        // The one with the sign was saved before the last one
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 100 : 200, this.chunks, Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, TEXT)),
                other, List.of(new BlockDetail(X - 16, Y, Z - 16, KNOWN))));
        this.rules = WITHOUT_SIGNS;
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertNull(signs(map));
        Assertions.assertEquals(1, shown(map).size());
        Assertions.assertFalse(isOnDisk("Private"));
        long[] versions = map.store().filesOf(0).stream().mapToLong(PieceStore.State::version).sorted().toArray();
        map.follow(WITH_SIGNS, 0);
        settle(map);
        SeenSigns signs = signs(map);
        Assertions.assertEquals(List.of(new SeenSigns.Sign(X & 63, Y - PatchBuilder.BOTTOM, Z & 63, 4, 6 + 8)), signs.all());
        Assertions.assertEquals(1, signs.outside());
        Assertions.assertEquals(1, shown(map).size(), "what was there stays");
        Assertions.assertTrue(isOnDisk(BlockDetail.SIGN));
        Assertions.assertFalse(isOnDisk("Private"), "only the world has the text");
        map.follow(WITHOUT_SIGNS, 0);
        settle(map);
        Assertions.assertNull(signs(map));
        Assertions.assertEquals(1, shown(map).size());
        Assertions.assertFalse(isOnDisk(BlockDetail.SIGN), "nothing is left of them");
        ByteBuffer file = ByteBuffer.wrap(Files.readAllBytes(this.folder.resolve("map/details.log")));
        Assertions.assertEquals(file.limit(), 16 + file.getInt(8), "nor in notes from before in the same file");
        Assertions.assertArrayEquals(versions, map.store().filesOf(0).stream().mapToLong(PieceStore.State::version).sorted().toArray(), "no block is drawn anew");
    }

    /** Whoever drew the land has read its chunks, but did not look for signs then. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void signsThatAreWantedOnlyAfterTheLandWasDrawnAreFound(boolean isReadAhead) throws IOException, InterruptedException {
        save(100, "minecraft:oak_sign[rotation=4,waterlogged=false]", new BlockDetail(X, Y, Z, TEXT));
        this.rules = WITHOUT_SIGNS;
        WorldDrawing map = map(LiveChunks.NONE);
        map.look(this.clock);
        map.notice(this.clock);
        Assertions.assertTrue(map.draw(NextTask.of(map, LATER * 2), this.builder, () -> DrawnLooks.of(this.shapes, 0), isReadAhead));
        map.follow(WITH_SIGNS, 0);
        settle(map);
        Assertions.assertNotNull(signs(map));
    }

    @Test
    void picturesOfSignsAreOnlyForWhatThePieceShows() throws IOException, InterruptedException {
        save(100, "minecraft:oak_sign[rotation=4,waterlogged=false]", new BlockDetail(X, Y, Z, TEXT), new BlockDetail(X - 1, Y, Z, BlockDetail.SIGN + "black\nnothing here"));
        this.rules = WITH_SIGNS;
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        SignFiles files = new SignFiles(Logger.getLogger("test"));
        files.open(map.store(), map.signs());
        SeenSigns signs = signs(map);
        // It is the first of its chunk, so the number for all texts stands behind it
        Assertions.assertEquals(1, signs.all().size(), "a sign that is not there any more does not count");
        Assertions.assertNull(read(files, map, 0, signs.texts() + 1), "nobody wants them yet");
        Assertions.assertEquals(0, files.version());
        Packs packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test"));
        files.follow(true, packs.open());
        long version = (signs.texts() + files.version()) % (1L << 52);
        MapFile file = read(files, map, 0, version);
        Assertions.assertEquals(SignPictures.BYTES, Pack.unzip(file.packed()).length);
        Assertions.assertNull(read(files, map, 0, version + 1));
        Assertions.assertNull(read(files, map, 1, version));
        Assertions.assertNull(files.read(map.store(), (X >> 6) + 1, Z >> 6, 0, version));
        // As after a kill of the server: its file says something else, but no chunk is newer than those that were read
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> chunk.equals(CHUNK) ? 50 : 100, this.chunks,
                Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, BlockDetail.SIGN + "red*\nwritten since"))));
        settle(map);
        Assertions.assertEquals(signs, signs(map), "nobody has noticed yet");
        Assertions.assertNull(read(files, map, 0, version), "browsers would keep the new text as the old version");
        settle(map);
        long next = (signs(map).texts() + files.version()) % (1L << 52);
        Assertions.assertNotEquals(version, next);
        Assertions.assertNull(read(files, map, 0, version));
        Assertions.assertFalse(Arrays.equals(Pack.unzip(file.packed()), Pack.unzip(read(files, map, 0, next).packed())));
        files.follow(false, null);
        Assertions.assertNull(read(files, map, 0, next));
        Assertions.assertEquals(0, files.version());
    }

    @Test
    void whatIsWrittenNowCanBeReadBeforeTheServerSavesIt() throws IOException, InterruptedException {
        String block = "minecraft:oak_sign[rotation=4,waterlogged=false]";
        save(100, null);
        this.rules = WITH_SIGNS;
        WorldDrawing map = map(this.memory);
        settle(map);
        SignFiles files = new SignFiles(Logger.getLogger("test"));
        files.open(map.store(), map.signs());
        files.follow(true, new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test")).open());
        this.memory.build(CHUNK, chunk(block), List.of(new BlockDetail(X, Y, Z, TEXT)));
        settle(map);
        long version = (signs(map).texts() + files.version()) % (1L << 52);
        byte[] written = Pack.unzip(read(files, map, 0, version).packed());
        Assertions.assertFalse(Arrays.equals(new byte[written.length], written));
        save((int) (this.clock / 1000) + 1, block, new BlockDetail(X, Y, Z, TEXT));
        touch(5000);
        settle(map);
        Assertions.assertEquals(version, (signs(map).texts() + files.version()) % (1L << 52));
        Assertions.assertArrayEquals(written, Pack.unzip(read(files, map, 0, version).packed()));
        // Nobody keeps in memory what the world has on the disk
        save((int) (this.clock / 1000) + 1, block);
        Assertions.assertNull(read(files, map, 0, version));
    }

    @Test
    void nobodyCanTryOutWhatHiddenSignsSay() throws IOException, InterruptedException {
        this.rules = WITH_SIGNS;
        save(100, "minecraft:oak_sign[rotation=4,waterlogged=false]", new BlockDetail(X, Y, Z, TEXT));
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        long number = signs(map).texts();
        map.close(this.clock);
        map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertEquals(number, signs(map).texts());
        WorldDrawing other = map(LiveChunks.NONE, "other");
        settle(other);
        Assertions.assertNotEquals(number, signs(other).texts(), "on another map the same signs have another number");
    }

    private static @Nullable MapFile read(@NotNull SignFiles files, @NotNull WorldDrawing map, int batch, long version) throws IOException {
        return files.read(map.store(), X >> 6, Z >> 6, batch, version);
    }

    @Test
    void aSignInAClosedRoomIsNotOnTheMap() throws IOException, InterruptedException {
        save(100, "minecraft:oak_sign[rotation=4,waterlogged=false]", new BlockDetail(X, Y, Z, TEXT));
        this.chunks.put(CHUNK, closed(this.chunks.get(CHUNK)));
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 200, this.chunks, Map.of(CHUNK, List.of(new BlockDetail(X, Y, Z, TEXT))));
        this.rules = WITH_SIGNS;
        WorldDrawing map = map(LiveChunks.NONE);
        settle(map);
        Assertions.assertNull(signs(map));
    }

    /** With stone everywhere above the floor but where something stands, and above all of that. */
    private static List<ChunkSection> closed(@NotNull List<ChunkSection> open) {
        ChunkSection section = open.getFirst();
        long[] data = section.data().clone();
        for (int i = 256; i < 4096; i++) {
            if ((data[i / 16] >>> i % 16 * 4 & 15) == 0) {
                data[i / 16] |= 1L << i % 16 * 4;
            }
        }
        return List.of(new ChunkSection(section.y(), section.kinds(), data));
    }

    @Test
    void signsWrittenOneByOneMakeTheSameFileAsAllAtOnce() throws IOException, InterruptedException {
        this.rules = WITH_SIGNS;
        save(100, null);
        WorldDrawing map = map(this.memory);
        settle(map);
        String[] blocks = {"minecraft:oak_wall_hanging_sign[facing=west,waterlogged=false]", "minecraft:oak_sign[rotation=15,waterlogged=false]", head(2)};
        String[] looks = {BlockDetail.SIGN + "black\none", TEXT, KNOWN};
        Map<ChunkPlace, List<BlockDetail>> details = new HashMap<>();
        for (int i = 0; i < blocks.length; i++) {
            ChunkPlace place = new ChunkPlace(CHUNK.x() + 1 - i, CHUNK.z());
            details.put(place, List.of(new BlockDetail(place.x() * 16 + (X & 15), Y, Z, looks[i])));
            this.chunks.put(place, chunk(blocks[i]));
            if (i == 1) {
                // Two in one chunk, of which the server tells in another order than its files
                ChunkSection section = this.chunks.get(place).getFirst();
                int at = 256 + (Z & 15) * 16 + (X & 15) + 1;
                section.data()[at / 16] |= 2L << at % 16 * 4;
                details.put(place, List.of(new BlockDetail(place.x() * 16 + (X & 15) + 1, Y, Z, looks[0]), details.get(place).getFirst()));
            }
            this.memory.build(place, this.chunks.get(place), List.of(new BlockDetail(place.x() * 16 + (X & 15), Y, Z, i < 2 ? BlockDetail.SIGN + "black\nfirst" : looks[i])));
            settle(map);
            // Somebody writes another text on the same block, and the server tells of it
            this.memory.answers.put(place, details.get(place).reversed());
            settle(map);
        }
        List<byte[]> built = filesOfProps(map);
        map.close(this.clock);
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 300, this.chunks, details);
        // The same secret for the numbers of the texts, and nothing else
        Files.createDirectories(this.folder.resolve("anew"));
        Files.copy(this.folder.resolve("map/details.log"), this.folder.resolve("anew/details.log"));
        DetailNotes.ofBlocks(this.folder.resolve("anew")).write(Map.of(new ChunkPlace(0, 0), new DetailNotes.Note(0, 0, List.of())));
        WorldDrawing anew = map(LiveChunks.NONE, "anew");
        settle(anew);
        Assertions.assertEquals(List.of(15, 15, 20 + 16 + 1), signs(anew).all().stream().map(SeenSigns.Sign::stand).toList());
        Assertions.assertArrayEquals(filesOfProps(anew).getFirst(), built.getFirst());
    }

    @Test
    void everyHeadLooksWhereItsBlockDoes() {
        // South, west, north and east, as the game has it: with rotation 0 a head looks north
        double[][] north = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int i = 0; i < 4; i++) {
            Looks.Stand stand = this.shapes.stand(this.shapes.numberOf(head(i * 4)));
            Assertions.assertEquals(at(.5, .25, .5, north[i][0], north[i][1]), looks(stand));
        }
        Map<String, List<Double>> onWalls = Map.of("south", at(.5, .5, .25, 0, 1), "north", at(.5, .5, .75, 0, -1),
                "east", at(.25, .5, .5, 1, 0), "west", at(.75, .5, .5, -1, 0));
        onWalls.forEach((facing, wanted) -> Assertions.assertEquals(wanted,
                looks(this.shapes.stand(this.shapes.numberOf("minecraft:player_wall_head[facing=" + facing + ",powered=false]"))), facing));
        Assertions.assertNull(this.shapes.stand(this.shapes.numberOf("minecraft:stone")));
    }

    private static List<Double> looks(Looks.Stand stand) {
        List<Double> all = new ArrayList<>();
        for (float number : new float[] {stand.x(), stand.y(), stand.z(), -stand.turn()[6], -stand.turn()[8]}) {
            all.add(Math.rint(number * 100) / 100 + 0.);
        }
        return all;
    }
}
