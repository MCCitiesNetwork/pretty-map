package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.Sight;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;

/** What works against the clock mostly waits, so all of it runs at once, but in a task of its own ({@code clockTest}): never beside tests that keep every core busy. */
@Timeout(60)
@Tag("clock")
class MapWorkerTest {

    /** Those that use several cores, count such threads, or need to be on time go one after the other. */
    private static final String CORES = "cores";

    @TempDir
    private Path folder;
    private final BlockingQueue<MapWorker.Change> changes = new LinkedBlockingQueue<>();
    private final TroublesTest.Log log = new TroublesTest.Log();
    /** So many times nobody can be told what is new. */
    private final AtomicInteger deaf = new AtomicInteger();

    private void hear(@NotNull MapWorker.Change change) {
        if (this.deaf.getAndDecrement() > 0) {
            throw new IllegalStateException("made up by a test");
        }
        this.changes.add(change);
    }

    /** What the server has in memory: nothing, until the test puts it there. */
    private static class Memory implements LiveChunks {

        final Map<ChunkPlace, List<ChunkSection>> chunks = new ConcurrentHashMap<>();
        final Queue<ChunkPlace> built = new ConcurrentLinkedQueue<>();

        void build(@NotNull ChunkPlace chunk, @NotNull String kind) {
            this.chunks.put(chunk, List.of(new ChunkSection(4, new String[] {kind}, null)));
            this.built.add(chunk);
        }

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            List<ChunkPlace> changed = new ArrayList<>();
            for (ChunkPlace next = this.built.poll(); next != null; next = this.built.poll()) {
                changed.add(next);
            }
            return changed;
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return this.chunks.get(chunk);
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return this.chunks.containsKey(chunk);
        }
    }

    private Packs packs;
    private volatile DrawingRules rules = DrawingRules.USUAL;
    private volatile boolean isBusy;
    /** The thread asks for the rules once in each turn. */
    private final AtomicInteger turns = new AtomicInteger();

    @BeforeEach
    void pack() throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        for (String block : new String[] {"stone", "gold_block", "black_concrete", "red_banner", "oak_sign"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"cube\"}}}");
        }
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":[{\"from\":"
                + "[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#a\"},\"down\":{\"texture\":\"#a\"}}}]}");
    }

    private void run(@NotNull ThrowingBody body) throws IOException, InterruptedException {
        run(world("one", "region"), LiveChunks.NONE, 100, body);
    }

    private void run(@NotNull MapWorld world, @NotNull LiveChunks live, int percent, @NotNull ThrowingBody body)
            throws IOException, InterruptedException {
        run(world, "map", live, percent, body);
    }

    private void run(@NotNull MapWorld world, @NotNull String folder, @NotNull LiveChunks live, int percent, @NotNull ThrowingBody body)
            throws IOException, InterruptedException {
        Path out = this.folder.resolve("map");
        Files.createDirectories(out);
        this.turns.set(0);
        this.packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), Logger.getLogger("test"));
        MapWorker worker = new MapWorker(this.packs, new ShapeFiles(out), new PropFiles(out), new HeadSkins(out, () -> SkinWebsites.NONE, numbers -> { }, Logger.getLogger("test")), new BannerFiles(out), new MapPictures(out, null, Logger.getLogger("test")), new SignFiles(Logger.getLogger("test")), new DisplayFiles(Logger.getLogger("test")), () -> this.isBusy, () -> {
            this.turns.incrementAndGet();
            return this.rules.withShare(percent);
        },
                this::hear, this.log.logger());
        worker.add(world, this.folder.resolve(folder), live, () -> true, (store, ground) -> { }, () -> { });
        Thread thread = Thread.ofPlatform().start(worker);
        try {
            body.run(worker);
        } finally {
            worker.stop();
            thread.join();
        }
    }

    private @NotNull MapWorld world(@NotNull String id, @NotNull String regions) {
        return new MapWorld(id, this.folder.resolve(regions), new MapArea(128, 128, 60, 63), WorldKind.LAND);
    }

    @FunctionalInterface
    private interface ThrowingBody {

        void run(@NotNull MapWorker worker) throws IOException, InterruptedException;
    }

    @Test
    void aSecondWorldLeavesTheFirstAlone() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS)));
        byte[] first = Files.readAllBytes(this.folder.resolve("map/list.gz"));
        run(worker -> {
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE, () -> true,
                    (store, ground) -> { }, () -> { });
            MapWorker.Change change = this.changes.poll(20, TimeUnit.SECONDS);
            Assertions.assertNotNull(change);
            Assertions.assertEquals("two", change.world());
            Assertions.assertEquals(1, worker.done());
        });
        Assertions.assertArrayEquals(first, Files.readAllBytes(this.folder.resolve("map/list.gz")));
        Assertions.assertTrue(Files.exists(this.folder.resolve("map/worlds/two/list.gz")));
    }

    /** Opening a very large world takes seconds. Until then none of its patches count, and nobody may take that for a map with nothing left to draw. */
    @Test
    void nothingIsSaidOfWhatIsLeftWhileAWorldOpens() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        run(worker -> {
            waitFor(() -> worker.hasCounted() && worker.left() == 0);
            List<Boolean> counted = new CopyOnWriteArrayList<>();
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE, () -> true,
                    (store, ground) -> { }, () -> counted.add(worker.hasCounted()));
            waitFor(() -> !counted.isEmpty() && worker.hasCounted() && worker.left() == 0);
            Assertions.assertEquals(List.of(false), counted);
            waitFor(() -> worker.progress().worlds().stream().filter(world -> world.hasCounted() && world.all() > 0 && world.left() == 0 && world.broken() == 0).count() == 2);
            Assertions.assertEquals(2, worker.done());
        });
    }

    /** Nothing is drawn until all furniture is known, which takes a while after a start. */
    @Test
    void nothingIsSaidOfWhatIsLeftBeforeTheFurnitureIsKnown() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        AtomicBoolean isKnown = new AtomicBoolean();
        run(worker -> {
            waitFor(() -> worker.hasCounted() && worker.left() == 0);
            worker.showProps("two", new Later(isKnown));
            AtomicBoolean isOpen = new AtomicBoolean();
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE, () -> true,
                    (store, ground) -> { }, () -> isOpen.set(true));
            waitFor(isOpen::get);
            int turns = this.turns.get();
            waitFor(() -> this.turns.get() > turns + 2);
            Assertions.assertFalse(worker.hasCounted());
            isKnown.set(true);
            waitFor(() -> worker.hasCounted() && worker.left() == 0);
            Assertions.assertEquals(2, worker.done());
        });
    }

    /** No furniture, but nobody knows that at first. */
    private record Later(@NotNull AtomicBoolean isKnown) implements Props {

        @Override
        public boolean isReady() {
            return this.isKnown.get();
        }

        @Override
        public @NotNull Collection<ChunkPlace> chunks() {
            return List.of();
        }

        @Override
        public @NotNull Collection<Placed> in(@NotNull ChunkPlace chunk) {
            return List.of();
        }

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return List.of();
        }
    }

    @Test
    void whatOnlyOlderVersionsWroteGoes() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Files.createDirectories(this.folder.resolve("map"));
        List<String> old = List.of("shapes.json.gz", "textures.gz", "props.gz", "tops.gz", "ground.gz", "looks.txt");
        for (String name : old) {
            Files.writeString(this.folder.resolve("map").resolve(name), "old");
        }
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS)));
        for (String name : old) {
            Assertions.assertTrue(Files.notExists(this.folder.resolve("map").resolve(name)), name);
        }
    }

    @Test
    void onlyLandWithOtherBlocksIsDrawnAgain() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Assertions.assertEquals(1, worker.done());
            // Saved again, but nobody built anything
            TestWorld.write(this.folder.resolve("region"), 200, "minecraft:stone", "minecraft:stone");
            Assertions.assertNull(this.changes.poll(7, TimeUnit.SECONDS));
            Assertions.assertEquals(1, worker.done());
            TestWorld.write(this.folder.resolve("region"), 300, "minecraft:stone", "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change");
        });
        // What was built while the map was not running is found as well, and nothing else is drawn
        run(worker -> {
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertEquals(0, worker.done());
        });
        TestWorld.write(this.folder.resolve("region"), 400, "minecraft:gold_block", "minecraft:gold_block");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS)));
    }

    @Test
    void allIsDrawnAnewWhenBlocksLookDifferentAfterAStart() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:gold_block");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing"));
        ChunkLedger ledger = new ChunkLedger(this.folder.resolve("map/chunks.gz"));
        Assertions.assertTrue(ledger.load());
        DrawnLooks was = ledger.looks();
        Assertions.assertNotNull(was);
        Assertions.assertTrue(was.count() > 2, "knows of stone and gold, though it ran only for a moment");
        run(worker -> {
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertEquals(0, worker.done());
        });
        // As if by a version that drew the same blocks in another way
        ledger.noteLooks(new DrawnLooks(was.count(), was.fingerprint(), was.style() - 1));
        ledger.save(Set.of());
        run(worker -> {
            for (int i = 0; i < 400 && worker.done() < 1; i++) {
                Thread.sleep(50);
            }
            Assertions.assertEquals(1, worker.done());
        });
        Assertions.assertTrue(ledger.load());
        Assertions.assertEquals(was, ledger.looks());
    }

    /** The server may be killed at any moment after a start, also before a world is open. */
    @Test
    void aWorldThatWasNotOpenYetIsDrawnAnewLater() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:gold_block");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing"));
        writeCube(this.folder.resolve("pack/assets/minecraft"));
        run(world("two", "nothing"), "map/worlds/two", LiveChunks.NONE, 100, worker -> waitFor(() -> this.turns.get() > 2));
        run(worker -> waitFor(() -> worker.done() == 1));
        this.changes.clear();
        run(worker -> {
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertEquals(0, worker.done(), "only once");
        });
    }

    /** With all six sides, as they are in the game. */
    private static void writeCube(@NotNull Path pack) throws IOException {
        String sides = Stream.of("up", "down", "north", "south", "west", "east")
                .map(side -> "\"" + side + "\":{\"texture\":\"#a\"}").collect(Collectors.joining(","));
        Files.writeString(pack.resolve("models/cube.json"), "{\"textures\":{\"a\":\"none\"},\"elements\":["
                + "{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{" + sides + "}}]}");
    }

    @Test
    void anotherPackIsUsedWithoutARestart() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Path other = this.folder.resolve("other-pack/assets/minecraft");
            Files.createDirectories(other.resolve("models"));
            this.packs.add(List.of(this.folder.resolve("other-pack")));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "pages load the shapes again");
            Assertions.assertEquals(1, worker.done(), "but nothing looks different");
            // With all six sides stone fills more of its place
            writeCube(other);
            this.packs.add(List.of(this.folder.resolve("other-pack")));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            for (int i = 0; i < 100 && worker.done() < 2; i++) {
                Thread.sleep(50);
            }
            Assertions.assertEquals(2, worker.done(), "drawn anew");
        });
    }

    @Test
    void hiddenBlocksAreGoneAndComeBack() throws IOException, InterruptedException {
        writeCube(this.folder.resolve("pack/assets/minecraft"));
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:gold_block");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            List<String> names = Files.readAllLines(this.folder.resolve("map/blocks.txt"));
            this.packs.use(null, List.of("minecraft:stone"));
            waitFor(() -> worker.done() == 2);
            Assertions.assertEquals(names, Files.readAllLines(this.folder.resolve("map/blocks.txt")), "the numbers stay");
            // The same again is nothing new
            this.packs.use(null, List.of("minecraft:stone"));
            Assertions.assertFalse(this.packs.isOther());
            this.packs.use(null, List.of());
            waitFor(() -> worker.done() == 3);
        });
    }

    @Test
    void nothingIsDrawnDuringAPauseAndAllOfItAfterwards() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Memory live = new Memory();
        this.rules = new DrawingRules(100, 5, 400, 0, true, DrawingRules.USUAL.details());
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Thread.sleep(4500);
            worker.pause(true);
            Thread.sleep(300);
            int turns = this.turns.get();
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertTrue(live.built.isEmpty(), "but it was noticed");
            Assertions.assertTrue(this.turns.get() - turns < 40, "it does not run in circles meanwhile: " + (this.turns.get() - turns));
            Assertions.assertEquals(1, worker.done());
            worker.pause(false);
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change");
            Assertions.assertEquals(2, worker.done());
        });
        // What was not drawn before the end is drawn after the next start
        run(world("one", "region"), live, 100, worker -> {
            worker.pause(true);
            live.build(new ChunkPlace(6, 6), "minecraft:gold_block");
            Thread.sleep(1500);
        });
        run(world("one", "region"), live, 100, worker -> waitFor(() -> worker.done() == 1));
    }

    /** The server may be killed at any moment after the command. */
    @Test
    void drawingAllAnewIsNotForgottenByAKill() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        run(worker -> Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing"));
        ChunkLedger onDisk = new ChunkLedger(this.folder.resolve("map/chunks.gz"));
        Assertions.assertTrue(onDisk.load());
        Assertions.assertEquals(1, onDisk.drawn().size());
        run(worker -> {
            worker.pause(true);
            waitFor(() -> this.turns.get() > 2);
            worker.redrawAll();
            int turns = this.turns.get();
            waitFor(() -> this.turns.get() > turns + 2);
            // While it still runs, as the end would save it as well
            ChunkLedger later = new ChunkLedger(this.folder.resolve("map/chunks.gz"));
            Assertions.assertTrue(later.load());
            Assertions.assertEquals(0, later.drawn().size());
        });
    }

    @Test
    void nobodyLooksForLampsWithoutANight() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        this.rules = new DrawingRules(100, 5, 400, 0, false, DrawingRules.USUAL.details());
        Path light = this.folder.resolve("map/light");
        run(worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            Thread.sleep(2000);
            Assertions.assertTrue(Files.notExists(light));
            this.rules = DrawingRules.USUAL;
            waitFor(() -> Files.exists(light));
        });
    }

    @Test
    void bannersAndSignsStayAsTheyAreWithAStart() throws IOException, InterruptedException {
        ChunkPlace chunk = new ChunkPlace(1, 2);
        // In one chunk, or on a slow computer the first run ends before the second of them is found
        long[] kinds = new long[256];
        int sign = 15 << 8 | 8 << 4 | 6;
        kinds[sign / 16] = 1L << sign % 16 * 4;
        TestWorld.writeWithDetails(this.folder.resolve("region"), place -> 100,
                Map.of(chunk, List.of(new ChunkSection(4, new String[] {"minecraft:red_banner[rotation=0]", "minecraft:oak_sign[rotation=0]"}, kinds))),
                Map.of(chunk, List.of(new BlockDetail(20, 79, 40, BlockDetail.BANNER + "white=creeper"),
                        new BlockDetail(22, 79, 40, BlockDetail.SIGN + "red\nsome text"))));
        this.rules = new DrawingRules(100, 5, 400, 0, false, Set.of(BlockDetail.Kind.values()));
        Path props = this.folder.resolve("map/props.log");
        // Also until it has looked through the files, as the notes say up to when
        run(worker -> waitFor(() -> Files.exists(props) && this.turns.get() > 20));
        Assertions.assertEquals(2, DetailNotes.ofBlocks(this.folder.resolve("map")).read(this.log.logger()).values().stream().mapToInt(note -> note.details().size()).sum());
        byte[] notes = Files.readAllBytes(this.folder.resolve("map/details.log"));
        Files.setLastModifiedTime(props, FileTime.fromMillis(5000));
        run(worker -> waitFor(() -> this.turns.get() > 20));
        Assertions.assertEquals(5000, Files.getLastModifiedTime(props).toMillis(), "the piece has not been written again");
        Assertions.assertArrayEquals(notes, Files.readAllBytes(this.folder.resolve("map/details.log")));
    }

    @Test
    void newLandWaitsWhileTheServerIsBusy() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        this.isBusy = true;
        run(worker -> {
            Assertions.assertNull(this.changes.poll(2, TimeUnit.SECONDS));
            Assertions.assertTrue(worker.isWaiting());
            this.isBusy = false;
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
        });
    }

    @Test
    void aWorldThatFailsLeavesTheOthersAlone() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        TestWorld.write(this.folder.resolve("other"), 100, "minecraft:gold_block", "minecraft:stone");
        Memory broken = new Memory() {

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                throw new IllegalStateException("made up by a test");
            }
        };
        Memory fine = new Memory();
        run(world("one", "region"), broken, 100, worker -> {
            worker.add(world("two", "other"), this.folder.resolve("map/worlds/two"), fine, () -> true, (store, ground) -> { }, () -> { });
            // Both are drawn, also the one that cannot say what is new
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            fine.build(new ChunkPlace(7, 7), "minecraft:stone");
            MapWorker.Change change = this.changes.poll(20, TimeUnit.SECONDS);
            Assertions.assertNotNull(change, "the other world goes on");
            Assertions.assertEquals("two", change.world());
            Thread.sleep(1000);
            Assertions.assertFalse(worker.hasEnded());
            Assertions.assertTrue(worker.isInTrouble());
            Assertions.assertEquals(1, this.log.count("Could not look for changes in one"));
        });
    }

    @Test
    void whatCouldNotBeToldIsToldLater() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Memory live = new Memory();
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            this.deaf.set(3);
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change");
            Assertions.assertEquals(2, worker.done());
            Assertions.assertEquals(1, this.log.count("Could not show what is new in one"));
        });
    }

    @Test
    void aChunkThatCannotBeReadDoesNotLoseTheOthers() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        AtomicInteger failures = new AtomicInteger(3);
        ChunkPlace bad = new ChunkPlace(6, 6);
        Memory live = new Memory() {

            @Override
            public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
                if (chunk.equals(bad) && holds(bad) && failures.getAndDecrement() > 0) {
                    throw new IllegalStateException("made up by a test");
                }
                return super.blocks(chunk);
            }
        };
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            live.build(bad, "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the change that failed at first");
            Assertions.assertTrue(failures.get() < 0);
        });
    }

    @Test
    void itIsKnownWhenTheThreadHasEnded() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        // Nobody can read the kinds of block out of a folder
        Files.createDirectories(this.folder.resolve("map").resolve(ShapeFiles.NAMES));
        run(worker -> {
            for (int i = 0; i < 500 && !worker.hasEnded(); i++) {
                Thread.sleep(10);
            }
            Assertions.assertTrue(worker.hasEnded());
            Assertions.assertEquals(1, this.log.count("The map stopped updating."));
        });
    }

    private static long builders() {
        return Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getName().equals("PrettyMap builder"))
                .count();
    }

    /** They say that they are done a moment before they are gone. Far below the time after which those with nothing to do end on their own, or one that was forgotten would pass. */
    private static void assertNoBuilders() throws InterruptedException {
        for (int i = 0; i < 100 && builders() > 0; i++) {
            Thread.sleep(10);
        }
        Assertions.assertEquals(0, builders(), "none is left after the end");
    }

    private @NotNull MapWorld large(int radius) {
        return new MapWorld("one", this.folder.resolve("region"), new MapArea(128, 128, radius, 63),
                WorldKind.LAND);
    }

    /** With several cores the map has to become the same as with one, whatever is built meanwhile, and from afar too. */
    @Test
    @ResourceLock(CORES)
    void severalThreadsDrawTheSameMap() throws IOException, InterruptedException {
        paint(Map.of("stone", 0x7f7f7f, "gold_block", 0xf5cc27, "black_concrete", 0x080a0f));
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:gold_block");
        AtomicLong most = new AtomicLong();
        List<SortedMap<String, Integer>> maps = new ArrayList<>();
        for (int percent : new int[] {100, 800}) {
            Memory live = new Memory();
            // Which thread meets a kind first is chance, and pieces name kinds by numbers in that order
            Files.createDirectories(this.folder.resolve("map"));
            Files.writeString(this.folder.resolve("map").resolve(ShapeFiles.NAMES), "minecraft:air\nminecraft:water\nminecraft:stone\nminecraft:gold_block\nminecraft:black_concrete\n");
            run(large(1500), live, percent, worker -> {
                for (int i = 0; i < 4000 && (i < 40 || worker.left() > 0 || worker.done() == 0); i++) {
                    if (i < 40) {
                        live.build(new ChunkPlace(i % 16, i / 4), i % 2 == 0 ? "minecraft:stone" : "minecraft:black_concrete");
                    }
                    most.accumulateAndGet(percent > 100 ? builders() : 0, Math::max);
                    Assertions.assertTrue(percent > 100 || builders() == 0, "one core needs no other threads");
                    Thread.sleep(10);
                }
                Assertions.assertEquals(0, worker.left());
                // The last changes have a rest first, of up to four seconds when drawing was slow. So all is drawn once nothing has changed for longer
                MapWorker.Change last;
                do {
                    last = this.changes.poll(6, TimeUnit.SECONDS);
                } while (last != null);
            });
            Assertions.assertEquals(0, this.log.count("Could not"));
            maps.add(pieces());
        }
        Assertions.assertTrue(most.get() > 1 || BuildThreads.count(800) == 1, "builders: " + most.get());
        for (int level = 0; level <= Picture.LAST; level++) {
            String start = level + "/";
            Assertions.assertTrue(level == PropWriter.LEVEL || maps.getFirst().keySet().stream().anyMatch(file -> file.startsWith(start)), "level " + level);
        }
        Assertions.assertEquals(maps.getFirst(), maps.getLast());
        assertNoBuilders();
    }

    /** Full blocks of one colour each. Those of the usual pack have none, so they cannot be seen from afar. */
    private void paint(@NotNull Map<String, Integer> blocks) throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        Files.createDirectories(pack.resolve("textures/block"));
        for (Map.Entry<String, Integer> block : blocks.entrySet()) {
            BufferedImage picture = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
            picture.setRGB(0, 0, 16, 16, IntStream.generate(block::getValue).limit(256).toArray(), 0, 16);
            ImageIO.write(picture, "png", pack.resolve("textures/block/" + block.getKey() + ".png").toFile());
            String faces = Stream.of("up", "down", "north", "south", "west", "east").map(side -> "\"" + side + "\":{\"texture\":\"#a\"}").collect(Collectors.joining(","));
            Files.writeString(pack.resolve("models/" + block.getKey() + ".json"), "{\"textures\":{\"a\":\"block/" + block.getKey()
                    + "\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{" + faces + "}}]}");
            Files.writeString(pack.resolve("blockstates/" + block.getKey() + ".json"), "{\"variants\":{\"\":{\"model\":\"" + block.getKey() + "\"}}}");
        }
    }

    /** The content of all files of the levels by their names, and then deletes the map. */
    private @NotNull SortedMap<String, Integer> pieces() throws IOException {
        SortedMap<String, Integer> sums = new TreeMap<>();
        try (Stream<Path> all = Files.walk(this.folder.resolve("map"))) {
            for (Path file : all.sorted(Comparator.reverseOrder()).toList()) {
                String level = file.getParent().getFileName().toString();
                if (level.matches("\\d+")) {
                    sums.put(level + "/" + file.getFileName(), Arrays.hashCode(Pack.unzip(Files.readAllBytes(file))));
                }
                Files.delete(file);
            }
        }
        return sums;
    }

    @Test
    @ResourceLock(CORES)
    void severalThreadsStopAndGoOnWithAnotherPack() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:gold_block");
        AtomicInteger first = new AtomicInteger();
        run(large(2500), LiveChunks.NONE, 400, worker -> {
            waitFor(() -> worker.done() > 3);
            Path other = this.folder.resolve("other-pack/assets/minecraft");
            Files.createDirectories(other.resolve("models"));
            this.packs.add(List.of(this.folder.resolve("other-pack")));
            int done = worker.done();
            waitFor(() -> worker.done() > done + 5);
            first.set(worker.done() + worker.left());
        });
        // Stopped in the middle: the rest comes now, and what was finished is not drawn again
        run(large(2500), LiveChunks.NONE, 400, worker -> {
            waitFor(() -> worker.done() > 0 && worker.left() == 0);
            Assertions.assertTrue(worker.done() < first.get(), worker.done() + " of " + first.get());
        });
        assertNoBuilders();
        Assertions.assertEquals(0, this.log.count("Could not"));
    }

    /** Builders are at work on other land while the world is exchanged, and none of what they bring may end up in the new one. */
    @Test
    @ResourceLock(CORES)
    void aWorldGetsAnotherAreaWhileItIsDrawn() throws IOException, InterruptedException {
        List<ChunkPlace> chunks = new ArrayList<>();
        for (int x = -16; x < 32; x++) {
            for (int z = -16; z < 32; z++) {
                chunks.add(new ChunkPlace(x, z));
            }
        }
        TestWorld.write(this.folder.resolve("region"), 100, chunks,
                chunk -> List.of(new ChunkSection(4, new String[] {"minecraft:stone"}, null)));
        Path out = this.folder.resolve("map");
        MapWorld small = world("one", "region");
        MapWorld large = new MapWorld("one", small.regions(), new MapArea(128, 128, 380, 63), WorldKind.LAND);
        Memory live = new Memory();
        run(large, live, 400, worker -> {
            waitFor(() -> worker.done() > 5);
            worker.remove("one");
            worker.add(small, out, live, () -> true, (store, ground) -> { }, () -> { });
            waitFor(() -> outside(out, small) == 0 && this.log.count("Deleted everything outside the new area of the map of one") > 0);
            Assertions.assertEquals(small.area(), DrawnArea.of(out, 63));
            waitFor(() -> worker.left() == 0);
            this.changes.clear();
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "a change after that");
            Assertions.assertEquals(0, outside(out, small));
        });
        Assertions.assertEquals(0, this.log.count("Could not"));
    }

    @Test
    void anotherSightDrawsTheWorldAnewOnce() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        MapWorld usual = world("one", "region");
        MapWorld dark = new MapWorld("one", usual.regions(), usual.area(), new Sight(WorldKind.LAND, Sight.ROOF, 5));
        run(usual, LiveChunks.NONE, 100, worker -> waitFor(() -> worker.done() == 1));
        run(dark, LiveChunks.NONE, 100, worker -> waitFor(() -> worker.done() == 1));
        for (MapWorld same : List.of(dark, new MapWorld("one", usual.regions(), usual.area(), new Sight(WorldKind.LAND, 7, 5)))) {
            this.changes.clear();
            run(same, LiveChunks.NONE, 100, worker -> {
                CountDownLatch isOpen = new CountDownLatch(1);
                worker.add(world("two", "nothing"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE, () -> true,
                        (store, ground) -> { }, isOpen::countDown);
                Assertions.assertTrue(isOpen.await(20, TimeUnit.SECONDS));
                Assertions.assertNull(this.changes.poll(1, TimeUnit.SECONDS), "a roof counts only for a world that has one");
            });
        }
    }

    private void save(int savedAt, @NotNull ChunkPlace... chunks) throws IOException {
        TestWorld.write(this.folder.resolve("region"), savedAt, List.of(chunks), chunk -> List.of(new ChunkSection(4, new String[] {"minecraft:stone"}, null)));
    }

    private boolean isDrawn(int patchX, int patchZ) {
        return IntStream.range(0, 4).anyMatch(i -> Files.exists(this.folder.resolve("map/0/" + (patchX * 2 + i % 2) + "_" + (patchZ * 2 + i / 2) + ".gz")));
    }

    /** Nobody has ever been in most of an area that reaches far. That takes no drawing, and whatever comes there later still shows. */
    @Test
    @ResourceLock(CORES)
    void landWhereNobodyHasBeenIsPassedUntilSomethingIsThere() throws IOException, InterruptedException {
        MapWorld wide = new MapWorld("one", this.folder.resolve("region"), new MapArea(0, 0, 8192, 8192, 63), WorldKind.LAND);
        Memory live = new Memory();
        ChunkPlace first = new ChunkPlace(5, 5);
        save(100, first);
        for (int percent : new int[] {100, 400}) {
            Path map = this.folder.resolve("map");
            if (percent == 400) {
                Files.move(map, this.folder.resolve("drawn-by-one"));
                Files.delete(this.folder.resolve("region/r.9.9.mca"));
                live.chunks.clear();
            }
            run(wide, live, percent, worker -> {
                waitFor(() -> worker.done() > 0 && worker.left() == 0);
                // The region is two patches wide, and those around it look at chunks in it
                Assertions.assertEquals(16, worker.done(), "of 4,096 patches");
                Assertions.assertTrue(isDrawn(0, 0));
                // Without waiting for the server to save it
                live.build(new ChunkPlace(-325, 200), "minecraft:gold_block");
                waitFor(() -> isDrawn(-21, 12));
                // And without news from the server, as when only its files tell. It lies at the edge of two patches
                save(200, new ChunkPlace(9 * 32, 9 * 32 + 5));
                waitFor(() -> isDrawn(18, 18));
                waitFor(() -> worker.done() == 19);
            });
        }
        // While the map was off
        save(300, new ChunkPlace(-400, -400));
        run(wide, live, 100, worker -> {
            waitFor(() -> isDrawn(-25, -25));
            waitFor(() -> worker.left() == 0);
            Assertions.assertTrue(worker.done() <= 4, "only the patches around it: " + worker.done());
        });
        // One that was there is not passed once its region is gone: what the map has of it goes
        Files.delete(this.folder.resolve("region/r.0.0.mca"));
        writeCube(this.folder.resolve("pack/assets/minecraft"));
        run(wide, live, 100, worker -> waitFor(() -> !isDrawn(0, 0)));
    }

    private static int outside(@NotNull Path folder, @NotNull MapWorld world) {
        try {
            return DrawnArea.outside(folder, world.area());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Test
    void aWorldThatIsGoneIsDrawnNoMore() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        Memory live = new Memory();
        run(world("one", "region"), live, 100, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS));
            waitFor(() -> worker.left() == 0);
            worker.remove("one");
            // It does one after the other, so once this one is open the first is gone
            CountDownLatch isGone = new CountDownLatch(1);
            worker.add(world("two", "nothing"), this.folder.resolve("map/worlds/two"), LiveChunks.NONE, () -> true,
                    (store, ground) -> { }, isGone::countDown);
            Assertions.assertTrue(isGone.await(20, TimeUnit.SECONDS));
            this.changes.clear();
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNull(this.changes.poll(3, TimeUnit.SECONDS));
            Assertions.assertEquals(1, live.built.size(), "nobody asks what was built there");
        });
        // Its files stay for when it comes back
        Assertions.assertTrue(Files.exists(this.folder.resolve("map/list.gz")));
    }

    private static void waitFor(@NotNull BooleanSupplier until) throws InterruptedException {
        for (int i = 0; i < 4000 && !until.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        Assertions.assertTrue(until.getAsBoolean());
    }

    /** With a share of one percent, drawing rests for a hundred times as long as it works. */
    @Test
    @ResourceLock(CORES)
    void changesAreFoundAndShownWhileNewLandHasToWait() throws IOException, InterruptedException {
        TestWorld.write(this.folder.resolve("region"), 100, "minecraft:stone", "minecraft:stone");
        List<Long> asked = new CopyOnWriteArrayList<>();
        Memory live = new Memory() {

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                asked.add(System.nanoTime());
                return super.changed();
            }
        };
        MapWorld large = new MapWorld("one", this.folder.resolve("region"), new MapArea(128, 128, 1000, 63),
                WorldKind.LAND);
        run(large, live, 1, worker -> {
            Assertions.assertNotNull(this.changes.poll(20, TimeUnit.SECONDS), "the first drawing");
            // The place that was just drawn has its rest first, which is up to four seconds
            Thread.sleep(4500);
            int done = worker.done();
            Assertions.assertTrue(worker.left() > 20, "new land waits: " + worker.left() + " left");
            asked.clear();
            long start = System.nanoTime();
            live.build(new ChunkPlace(7, 7), "minecraft:gold_block");
            Assertions.assertNotNull(this.changes.poll(3, TimeUnit.SECONDS), "the change");
            Thread.sleep(Math.max(0, 3000 - (System.nanoTime() - start) / 1_000_000));
            Assertions.assertTrue(asked.size() >= 8, "asked " + asked.size() + " times in three seconds");
            Assertions.assertTrue(worker.done() - done < 6, "drew " + (worker.done() - done) + " in three seconds");
        });
    }
}
