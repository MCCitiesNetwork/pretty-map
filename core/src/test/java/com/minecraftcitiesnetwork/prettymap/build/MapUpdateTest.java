package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.EarlyPacker;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import com.minecraftcitiesnetwork.prettymap.store.StepsReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * However things are built, saved and lost, in the end all files have to be the same as those of a map that was drawn
 * only now. The map lies around the place where all levels have their edges.
 */
@Execution(ExecutionMode.CONCURRENT)
class MapUpdateTest {

    private static final int ROUNDS = Integer.getInteger("prettymap.rounds", 12);
    private static final int EVERY = Integer.getInteger("prettymap.every", 6);
    private static final int EDGE = 21;
    /** Later than anything that has to rest. */
    private static final long LATER = 1L << 42;
    /** The test never puts a kind of block on disk. */
    private static final WorldDrawing.Shapes NO_NAMES = () -> new DrawnLooks(0, 0, 0);

    @TempDir
    private Path folder;
    private final Random random = new Random(Long.getLong("prettymap.seed", 5));
    private final RandomWorld world = new RandomWorld(this.random, new ChunkPlace(-EDGE, -EDGE),
            new ChunkPlace(EDGE - 1, EDGE - 1));
    private final PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
    private final EarlyPacker packer = new EarlyPacker();
    /** What every version of a file that was ever shown held. */
    private final Map<PieceStore.State, String> given = new HashMap<>();
    /** What a page has loaded. */
    private final Map<PieceStore.Key, byte[]> page = new HashMap<>();
    private final Map<PieceStore.Key, Integer> pageVersions = new HashMap<>();
    private RandomWorld.Copy saved = this.world.copy();
    private int savedAt = 1000;
    private int steps;
    private long clock = LATER;
    /** After reading so many more chunks, the drawing is told to stop. */
    private int stopAfter = Integer.MAX_VALUE;
    private final ReadThreads threads = new ReadThreads();
    private final RandomProps props = new RandomProps(this.random, EDGE);
    private PropFiles models;
    private HeadSkins skins;
    private boolean isWatched = true;
    /** What the settings say of the map. */
    private MapArea area = new MapArea(0, 0, 250, 63);
    /** What is drawn of the world. Null: all of it. */
    private @Nullable Land land;

    private final class Memory implements LiveChunks {

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            return MapUpdateTest.this.world.built();
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            MapUpdateTest.this.stopAfter--;
            return MapUpdateTest.this.world.at(chunk.x(), chunk.z());
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return true;
        }
    }

    @AfterEach
    void close() {
        this.threads.close();
        this.world.checkThatNobodyWroteIntoIt();
    }

    private @NotNull WorldDrawing open(@NotNull String name, @NotNull LiveChunks live) throws IOException {
        if (this.models == null) {
            this.models = new PropFiles(this.folder);
            this.skins = new HeadSkins(this.folder, () -> SkinWebsites.NONE, numbers -> { }, Logger.getLogger("test"));
        }
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), this.area,
                WorldKind.LAND), this.folder.resolve(name), live, () -> this.isWatched, this.models, this.skins, new BannerFiles(this.folder), new MapPictures(this.folder, null, Logger.getLogger("test")),
                this.threads, () -> this.stopAfter <= 0, Logger.getLogger("test"));
        map.showOnly(this.land);
        map.showLooks(new RandomWorld.KnownLooks());
        map.showProps(name.equals("map") ? this.props : this.props.now());
        return map;
    }

    private void drawAll(@NotNull WorldDrawing map) throws IOException {
        this.props.change();
        drawNow(map);
    }

    private void drawNow(@NotNull WorldDrawing map) throws IOException {
        map.look(0);
        map.notice(0);
        for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null; task = NextTask.of(map, LATER)) {
            Assertions.assertTrue(map.draw(task, this.builder, NO_NAMES, false));
        }
    }

    /** Tells the page, which then loads what is different. */
    private void show(@NotNull WorldDrawing map) throws IOException {
        List<PieceStore.State> files = new ArrayList<>();
        map.show(this.clock += 100_000, change -> files.addAll(change.files()));
        for (PieceStore.State state : files) {
            if (state.pieces() == 0) {
                this.page.remove(state.key());
                this.pageVersions.remove(state.key());
                continue;
            }
            int has = this.pageVersions.getOrDefault(state.key(), -1);
            MapFile file = map.store().read(state.key(), state.version(), has);
            Assertions.assertNotNull(file);
            Assertions.assertTrue(file.isFixed());
            byte[] old = this.page.getOrDefault(state.key(), new byte[0]);
            byte[] content = StepsReader.apply(old, file.packed());
            this.steps += Pack.unzip(file.packed()).length < content.length ? 1 : 0;
            this.page.put(state.key(), content);
            this.pageVersions.put(state.key(), state.version());
            String sum = Arrays.hashCode(content) + " " + content.length;
            Assertions.assertEquals(sum, this.given.computeIfAbsent(state, key -> sum), "one version, two contents");
        }
    }

    private void saveWorld() throws IOException {
        TestWorld.write(this.folder.resolve("region"), ++this.savedAt, this.world.all(),
                chunk -> this.world.at(chunk.x(), chunk.z()));
        this.saved = this.world.copy();
        this.props.save();
    }

    @Test
    void allFilesAreAsIfDrawnNow() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        show(map);
        for (int round = 0; round < ROUNDS; round++) {
            boolean wasKilled = false;
            for (int left = this.random.nextInt(1, 5); left > 0; left--) {
                this.world.change(this.random.nextInt(-300, 300) / (this.random.nextBoolean() ? 1 : 12),
                        this.random.nextInt(-300, 300) / (this.random.nextBoolean() ? 1 : 12));
            }
            switch (this.random.nextInt(8)) {
                case 0 -> saveWorld();
                case 1 -> {
                    // Stopped as it should be, with something built that the map has not seen yet
                    map.save(0);
                    saveWorld();
                    this.world.built();
                    map = open("map", new Memory());
                }
                case 2 -> {
                    // Killed: what was not saved is lost, but may be on the map
                    drawAll(map);
                    show(map);
                    this.world.restore(this.saved);
                    this.props.restore();
                    this.saved = this.world.copy();
                    map = open("map", new Memory());
                    wasKilled = true;
                }
                case 3 -> map.save(0);
                default -> { }
            }
            drawAll(map);
            show(map);
            if (wasKilled || round % EVERY == EVERY - 1 || round == ROUNDS - 1) {
                compare(map, round);
            }
        }
        Assertions.assertTrue(this.page.keySet().stream().anyMatch(key -> key.level() == PropWriter.LEVEL));
        Assertions.assertTrue(this.steps > ROUNDS, "pages mostly load only differences: " + this.steps);
    }

    /** The border moves, goes and comes back, while the map runs and while it does not. */
    @Test
    void theLandEndsWhereItEndsNow() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        show(map);
        for (int round = 0; round < ROUNDS; round++) {
            int x = this.random.nextInt(-200, 200);
            int z = this.random.nextInt(-200, 200);
            int reach = this.random.nextInt(20, 300);
            this.land = this.random.nextInt(5) == 0 ? null
                    : (blockX, blockZ) -> Math.hypot(blockX - x, blockZ - z) < reach;
            this.world.change(this.random.nextInt(-300, 300), this.random.nextInt(-300, 300));
            switch (this.random.nextInt(3)) {
                case 0 -> {
                    map.save(0);
                    map = open("map", new Memory());
                }
                // Killed right after the border moved, before or after some of it was drawn
                case 1 -> {
                    map.showOnly(this.land);
                    for (int left = this.random.nextInt(4); left > 0 && NextTask.of(map, LATER) != null; left--) {
                        map.draw(NextTask.of(map, LATER), this.builder, NO_NAMES, false);
                    }
                    show(map);
                    saveWorld();
                    map = open("map", new Memory());
                }
                default -> map.showOnly(this.land);
            }
            drawAll(map);
            show(map);
            compare(map, round);
        }
    }

    /** The first drawing was killed before anything was written down, and then the land became smaller. */
    @Test
    void whatIsLeftOfAKilledDrawingGoesAsWell() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        this.land = (x, z) -> x > 40 && z > 40;
        map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 0);
    }

    /** Files are written one after the other, so some are new after a kill, and the others from before. */
    @Test
    void aKillBetweenTwoFilesLosesNothing() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        for (int round = 0; round < Math.max(8, ROUNDS / 2); round++) {
            Map<Path, byte[]> before = everything();
            if (round % 3 < 2) {
                // High enough to be seen from afar
                int x = this.random.nextInt(-240, 240);
                int z = this.random.nextInt(-240, 240);
                this.world.fill(x, 100, z, x + 30, 120 + round, z + 30, 7);
            } else {
                int reach = this.random.nextInt(60, 300);
                this.land = (x, z) -> Math.hypot(x, z) < reach;
                map.showOnly(this.land);
            }
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            killBetween(before);
            if (round % 2 == 1) {
                // Killed once more, before anything is drawn
                open("map", new Memory());
            }
            map = open("map", new Memory());
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
            // All of it again: where land ends, more is drawn anew than needed, which would hide what is missing
            this.land = null;
            map.showOnly(null);
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            map.save(0);
        }
    }

    private @NotNull Map<Path, byte[]> everything() throws IOException {
        Map<Path, byte[]> all = new HashMap<>();
        try (Stream<Path> files = Files.walk(this.folder.resolve("map"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                all.put(file, Files.readAllBytes(file));
            }
        }
        return all;
    }

    /** Takes back what was written last, as if the server had been killed before that. */
    private void killBetween(@NotNull Map<Path, byte[]> before) throws IOException {
        Map<Path, byte[]> now = everything();
        List<Path> written = new ArrayList<>(now.keySet());
        // Notes are written ahead of the files, but for those that are the files of props
        written.removeIf(file -> file.toString().endsWith(".log") && !file.endsWith("props.log") || Arrays.equals(now.get(file), before.get(file)));
        Map<Path, FileTime> times = new HashMap<>();
        for (Path file : written) {
            times.put(file, Files.getLastModifiedTime(file));
        }
        written.sort(Comparator.comparing(times::get));
        if (written.isEmpty()) {
            return;
        }
        // Of the rough levels there are few files, so each level gets the same chance
        List<Path> folders = written.stream().map(Path::getParent).distinct().toList();
        Path folder = folders.get(this.random.nextInt(folders.size()));
        List<Path> ends = written.stream().filter(file -> file.getParent().equals(folder)).toList();
        int end = written.indexOf(ends.get(this.random.nextInt(ends.size())));
        for (Path file : written.subList(end, written.size())) {
            if (before.containsKey(file)) {
                byte[] was = before.get(file);
                boolean isLonger = Arrays.mismatch(was, now.get(file)) == was.length;
                // What was added at the end came bit by bit
                Files.write(file, isLonger ? Arrays.copyOf(now.get(file), this.random.nextInt(was.length, now.get(file).length + 1)) : was);
            } else {
                Files.delete(file);
            }
        }
    }

    /** The land from afar covers a square on a coarse grid, which is another one then. */
    @Test
    void anotherRadiusOrMiddleKeepsTheLand() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        show(map);
        map.save(0);
        for (MapArea next : List.of(new MapArea(0, 0, GroundMap.STEP + 250, 63), new MapArea(GroundMap.STEP, 0, GroundMap.STEP + 250, 63),
                new MapArea(-100, 50, 400, 63), new MapArea(0, 0, 250, 63))) {
            this.area = next;
            this.world.change(this.random.nextInt(-200, 200), this.random.nextInt(-200, 200));
            Map<String, byte[]> before = seenFromAfar();
            map = open("map", new Memory());
            // Only what is close to the middle, as there is no world beyond
            map.look(0);
            map.notice(0);
            for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null && task.isChange(); task = NextTask.of(map, LATER)) {
                map.draw(task, this.builder, NO_NAMES, false);
            }
            show(map);
            map.save(0);
            Assertions.assertTrue(seenFromAfar().keySet().containsAll(before.keySet()), next.toString());
            Assertions.assertNotNull(map.ground().heightsAt(3, 3), next.toString());
        }
        drawAll(map);
        show(map);
        compareFiles(map, 0);
    }

    /** Leaves nothing behind that a map which was always that small would not have. */
    @Test
    void whatIsOutsideASmallerMapGoes() throws IOException {
        saveWorld();
        this.area = new MapArea(0, 0, 500, 63);
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        show(map);
        map.save(0);
        for (MapArea next : List.of(new MapArea(0, 0, 250, 63), new MapArea(-300, 200, 300, 63), new MapArea(0, 0, 500, 63),
                // The coarse grid begins at 0 here, with land right beside it that goes
                new MapArea(200, 200, 190, 63), new MapArea(100, 100, 120, 300, 63), new MapArea(GroundMap.STEP, 0, 500, 63))) {
            this.area = next;
            map = open("map", new Memory());
            drawAll(map);
            trimAll(map);
            show(map);
            compare(map, next.hashCode());
            map.save(0);
        }
    }

    /** Killed while the land outside goes. Then the map is as small as before, or large again. */
    @Test
    void aKillWhileLandOutsideGoesLosesNothing() throws IOException {
        saveWorld();
        MapArea large = new MapArea(0, 0, 500, 63);
        this.area = large;
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        for (int round = 0; round < Math.max(8, ROUNDS / 2); round++) {
            this.area = new MapArea(this.random.nextInt(-300, 300), this.random.nextInt(-300, 300), 250, 63);
            MapArea small = this.area;
            map = open("map", new Memory());
            Map<Path, byte[]> before = everything();
            map.trim();
            if (round % 2 == 0) {
                // Before the first file goes
                killBetween(before);
            } else {
                for (int left = this.random.nextInt(8); left > 0; left--) {
                    map.trim();
                }
            }
            this.area = round % 4 < 2 ? large : small;
            map = open("map", new Memory());
            drawNow(map);
            trimAll(map);
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
            this.area = large;
            map.save(0);
            map = open("map", new Memory());
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            map.save(0);
        }
    }

    private static void trimAll(@NotNull WorldDrawing map) {
        int steps = 0;
        while (map.trim()) {
            Assertions.assertTrue(++steps < 10_000, "it never ends");
        }
    }

    private @NotNull Map<String, byte[]> seenFromAfar() throws IOException {
        Map<String, byte[]> all = new HashMap<>();
        for (String file : files("map")) {
            if (file.matches("[3-6]/.*")) {
                all.put(file, Files.readAllBytes(this.folder.resolve("map").resolve(file)));
            }
        }
        return all;
    }

    @Test
    void landFromAfarThatIsBrokenOrGoneIsDrawnAgain() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.save(0);
        List<String> far = seenFromAfar().keySet().stream().filter(file -> file.startsWith("3/")).sorted().toList();
        Assertions.assertTrue(far.size() > 1);
        Files.write(this.folder.resolve("map").resolve(far.getFirst()), new byte[0]);
        Files.delete(this.folder.resolve("map").resolve(far.getLast()));
        map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 0);
    }

    /** Nothing else says that the file is behind, so whoever draws that land anew has to look at it, at the latest when all is saved. */
    @Test
    void aFileFromAfarThatIsBehindIsRightOnceItsLandIsDrawnAnew() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        Path file = this.folder.resolve("map/4/0_0.gz");
        byte[] old = Files.readAllBytes(file);
        this.world.fill(100, 100, 100, 130, 200, 130, 7);
        drawNow(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        Assertions.assertFalse(Arrays.equals(old, Files.readAllBytes(file)));
        Files.write(file, old);
        saveWorld();
        map = open("map", new Memory());
        map.redraw();
        drawNow(map);
        map.save(0);
        compareFiles(map, 0);
    }

    /** Somebody builds again before that land has come back. It was up to date in memory, but the file no longer held the rest of it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void buildingInLandWhoseFileJustBrokeLosesNothing(boolean isInOnePatch) throws IOException {
        this.area = new MapArea(0, 0, 330, 63);
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        this.world.fill(100, 100, 100, 106, 130, 106, 7);
        this.world.fill(300, 100, 100, 306, 130, 106, 7);
        drawNow(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        map.relax();
        Files.write(this.folder.resolve("map/3/0_0.gz"), new byte[] {1, 2, 3});
        this.world.fill(110, 100, 110, 116, 130, 116, 5);
        if (isInOnePatch) {
            map.look(0);
            map.notice(0);
            Assertions.assertTrue(map.draw(NextTask.of(map, LATER), this.builder, NO_NAMES, false));
            this.world.fill(120, 100, 110, 126, 130, 116, 5);
        } else {
            this.world.fill(310, 100, 110, 316, 130, 116, 5);
        }
        drawNow(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        compareFiles(map, 0);
        // What is in memory of that land by now has to be up to date, too
        this.world.fill(70, 100, 110, 76, 130, 116, 3);
        drawNow(map);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 1);
    }

    /** A file breaks while the map runs, and the server stops at the worst moment: nothing may say by then that there never was any land. */
    @ParameterizedTest
    @ValueSource(strings = {"", "3", "4", "5", "killed"})
    void landFromAfarThatBreaksJustBeforeAStopIsDrawnAgain(String closed) throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        map.save(0);
        map.relax();
        Files.write(this.folder.resolve("map/3/0_0.gz"), new byte[] {1, 2, 3});
        // Beside the land in that file, but not at its edge
        this.world.fill(-62, 100, -62, -52, 150, -52, 7);
        drawNow(map);
        if (closed.equals("killed")) {
            // The first of what show does
            map.ground().draw();
        } else {
            // Nothing can be written into this folder any more
            Path folder = this.folder.resolve("map").resolve(closed);
            Assumptions.assumeTrue(Files.getFileStore(folder).supportsFileAttributeView("posix"));
            if (!closed.isEmpty()) {
                Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-xr-xr-x"));
                Assumptions.assumeFalse(Files.isWritable(folder), "somebody who may write everywhere");
            }
            map.show(this.clock += 100_000, change -> { });
            map.close(0);
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        // All that was built since the last save comes again
        saveWorld();
        map = open("map", new Memory());
        drawNow(map);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 0);
    }

    @Test
    void afterAFailureAllFilesAreAsIfDrawnNow() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        int failures = 0;
        // Each in a quarter of its own, or the next one would repair what is seen from afar
        int corner = 0;
        for (int level : new int[] {0, 1, 2, 8}) {
            int x = corner % 2 * 300 - 200;
            int z = corner / 2 * 300 - 200;
            corner++;
            this.world.fill(x, 100, z, x + 40, 150, z + 40, 7);
            map.look(0);
            map.notice(0);
            List<Path> inTheWay = new ArrayList<>();
            try (Stream<Path> files = Files.list(this.folder.resolve("map/" + level))) {
                for (Path file : files.toList()) {
                    inTheWay.add(Files.createDirectory(file.resolveSibling(file.getFileName() + ".new")));
                }
            }
            // Patches around it may have nothing to write
            boolean hasFailed = false;
            for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null && !hasFailed; task = NextTask.of(map, LATER)) {
                hasFailed = !map.draw(task, this.builder, NO_NAMES, false);
            }
            failures += hasFailed ? 1 : 0;
            for (Path each : inTheWay) {
                Files.delete(each);
            }
            drawNow(map);
        }
        Assertions.assertEquals(4, failures);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 0);
    }

    /** Journals know of changes, but new land would have to be drawn again after a kill. */
    @Test
    void newLandIsWrittenDownSoonerThanChanges() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        this.props.change();
        map.look(0);
        map.notice(0);
        map.draw(NextTask.of(map, LATER), this.builder, NO_NAMES, false);
        long now = System.currentTimeMillis();
        NextTask.of(map, LATER);
        Assertions.assertFalse(map.isSaveDue(now + 50_000));
        Assertions.assertTrue(map.isSaveDue(now + 70_000));
        // It should not write all the time in a large world, but a disk that hung for a minute must not put it off for an hour
        Assertions.assertFalse(map.isSaveDue(now + 140_000, 3_000));
        Assertions.assertTrue(map.isSaveDue(now + 160_000, 3_000));
        Assertions.assertFalse(map.isSaveDue(now + 590_000, 60_000));
        Assertions.assertTrue(map.isSaveDue(now + 610_000, 60_000));
        drawNow(map);
        map.save(now);
        this.world.fill(0, 100, 0, 9, 200, 9, 7);
        drawNow(map);
        Assertions.assertFalse(map.isSaveDue(now + 290_000));
        Assertions.assertTrue(map.isSaveDue(now + 310_000));
        // The more there is to write, the longer that waits
        Path notes = this.folder.resolve("map/chunks.gz");
        try (RandomAccessFile file = new RandomAccessFile(notes.toFile(), "rw")) {
            file.setLength(100_000_000);
        }
        Assertions.assertFalse(map.isSaveDue(now + 490_000));
        Assertions.assertTrue(map.isSaveDue(now + 510_000));
        map.save(now);
        Assertions.assertTrue(Files.size(notes) < 100_000);
        Assertions.assertFalse(map.isSaveDue(now + 310_000), "nothing is new");
    }

    @Test
    void changesWaitForOthersWhileNobodyLooks() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        show(map);
        this.isWatched = false;
        long start = LATER - 100_000;
        this.world.fill(0, 100, 0, 9, 200, 9, 7);
        map.notice(start);
        Assertions.assertNull(NextTask.of(map, start + 25_000));
        this.world.fill(0, 100, 0, 9, 200, 9, 1);
        map.notice(start + 25_000);
        WorldDrawing.Task task = NextTask.of(map, start + 35_000);
        Assertions.assertNotNull(task, "it does not wait longer because of the second one");
        Assertions.assertTrue(task.isChange());
        this.isWatched = true;
        Assertions.assertNotNull(NextTask.of(map, start + 5_000), "at once when somebody opens the map");
        Assertions.assertTrue(map.isNoticeDue(start + 25_200));
        this.isWatched = false;
        Assertions.assertFalse(map.isNoticeDue(start + 29_000));
        Assertions.assertTrue(map.isNoticeDue(start + 30_000));
        drawNow(map);
        show(map);
        compareFiles(map, 0);
    }

    @Test
    void nothingIsReadBeyondTheLand() throws IOException {
        saveWorld();
        this.land = (x, z) -> false;
        WorldDrawing map = open("map", new Memory());
        this.stopAfter = 1;
        drawAll(map);
        Assertions.assertEquals(1, this.stopAfter);
        Assertions.assertEquals(List.of(), files("map"));
    }

    @Test
    void whatTheServerLostIsTakenBack() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        for (int round = 0; round < 8; round++) {
            saveWorld();
            map.save(0);
            // One high tower, so that it shows from afar as well
            int x = this.random.nextInt(-240, 240);
            int z = this.random.nextInt(-240, 240);
            this.world.fill(x, 100, z, x + 9, 200, z + 9, 7);
            drawAll(map);
            show(map);
            this.world.restore(this.saved);
                    this.props.restore();
            this.saved = this.world.copy();
            map = open("map", new Memory());
            drawAll(map);
            show(map);
            compare(map, round);
        }
    }

    /** Twice, each time with something else. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void aStopInTheMiddleLosesNothing(int part) throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        this.random.setSeed(this.random.nextLong() + part);
        for (int round = 0; round < ROUNDS; round++) {
            for (int left = this.random.nextInt(1, 4); left > 0; left--) {
                this.world.change(this.random.nextInt(-300, 300), this.random.nextInt(-300, 300));
            }
            this.props.change();
            this.stopAfter = this.random.nextInt(1, 1500);
            map.look(0);
            map.notice(0);
            for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null && this.stopAfter > 0; task = NextTask.of(map, LATER)) {
                map.draw(task, this.builder, NO_NAMES, false);
            }
            map.save(0);
            this.stopAfter = Integer.MAX_VALUE;
            // The server saves its worlds after the map has stopped
            saveWorld();
            this.world.built();
            map = open("map", new Memory());
            if (round % EVERY == EVERY - 1 || round == ROUNDS - 1) {
                drawAll(map);
                map.show(this.clock += 100_000, change -> { });
                compareFiles(map, round);
                map.save(0);
                map = open("map", new Memory());
            }
        }
    }

    /** Other threads read while the server saves, and what was read too early is found out. */
    @Test
    void readingAheadMissesNothing() throws IOException {
        for (int round = 0; round < ROUNDS / 4 + 1; round++) {
            saveWorld();
            WorldDrawing map = open("map", LiveChunks.NONE);
            map.redraw();
            for (WorldDrawing.Task task = NextTask.of(map, LATER); task != null; task = NextTask.of(map, LATER)) {
                map.draw(task, this.builder, NO_NAMES, true);
                if (this.random.nextInt(4) == 0) {
                    this.world.change(this.random.nextInt(-300, 300), this.random.nextInt(-300, 300));
                    saveWorld();
                    map.look(0);
                }
            }
            drawAll(map);
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
            map.relax();
            map.save(0);
        }
        Assertions.assertTrue(this.threads.worked() > 0);
    }

    /** After drawing one of them the ledger knows the new blocks, so only what waits tells that the other one is behind. */
    @Test
    void aStopBetweenTwoPatchesThatShowTheSameChangeLosesNothing() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        map.save(0);
        for (int round = 0; round < 4; round++) {
            this.world.fill(-10, 100, 100, 9, 120 + round, 111, 7);
            map.notice(0);
            Assertions.assertTrue(map.draw(NextTask.of(map, LATER), this.builder, NO_NAMES, false));
            Assertions.assertNotNull(NextTask.of(map, LATER), "the other one");
            map.save(0);
            saveWorld();
            this.world.built();
            map = open("map", new Memory());
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
            map.save(0);
        }
    }

    /** Reading a chunk for its neighbour tells the ledger how it is now, so nothing else would find it again. */
    @Test
    void whatIsBuiltBesideAChangeJustBeforeItIsDrawnIsNotLost() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        drawAll(map);
        for (int round = 0; round < 4; round++) {
            this.world.fill(118, 100, 100, 127, 120 + round, 111, 7);
            map.notice(0);
            // So far away that it is read for the light, but not drawn. And nobody has said so yet
            this.world.fill(146, 100, 100, 157, 130 + round, 111, 7);
            Assertions.assertTrue(map.draw(NextTask.of(map, LATER), this.builder, NO_NAMES, false));
            drawNow(map);
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
        }
    }

    /**
     * Things are built, and the border moves, while patches are built that were read before and are written later. Twice, as most of what goes wrong here
     * only does so when a change comes at the right moment.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void whatChangesWhilePatchesAreBuiltIsNotLost(int part) throws IOException {
        if (part > 1) {
            this.random.setSeed(this.random.nextLong() + part);
        }
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        int late = 0;
        for (int round = 0; round < ROUNDS / 2 + 1; round++) {
            map.redraw();
            List<Flight> flights = new ArrayList<>();
            WorldDrawing.Task task = NextTask.of(map, LATER);
            while (task != null || !flights.isEmpty()) {
                if (task != null && task.isChange()) {
                    map.draw(task, this.builder, NO_NAMES, false);
                } else if (task != null && !map.canTakeOff(task)) {
                    map.draw(task, this.builder, NO_NAMES, false);
                } else if (task != null && flights.size() < 3) {
                    flights.add(map.takeOff(task, 3));
                    NextTask.of(map, LATER);
                    Assertions.assertTrue(map.left() > 0, "it is not up to date yet");
                } else {
                    // Whichever is finished first
                    Flight flight = flights.remove(this.random.nextInt(flights.size()));
                    late += flight.late().size();
                    map.land(flight, flight.build(this.builder, this.packer), null, 0, NO_NAMES);
                }
                if (this.random.nextInt(4) == 0) {
                    this.world.change(this.random.nextInt(-300, 300), this.random.nextInt(-300, 300));
                    this.props.change();
                    map.notice(0);
                }
                if (this.random.nextInt(30) == 0) {
                    int edge = this.random.nextInt(-200, 200);
                    this.land = this.random.nextBoolean() ? null : (x, z) -> x < edge;
                    map.showOnly(this.land);
                }
                task = NextTask.of(map, LATER);
            }
            map.show(this.clock += 100_000, change -> { });
            compareFiles(map, round);
        }
        Assertions.assertTrue(late > 0, "something was built just then");
    }

    /** Otherwise the builders would stand still between patches, with much of their share left. */
    @Test
    void workCountsFromTheOldestPatchThatIsBeingBuilt() throws IOException, InterruptedException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        map.notice(0);
        Semaphore finished = new Semaphore(0);
        try (BuildThreads builders = new BuildThreads(finished::release)) {
            Flight first = map.takeOff(NextTask.of(map, LATER), 1);
            Flight second = map.takeOff(NextTask.of(map, LATER), 1);
            Assertions.assertNotNull(first);
            Assertions.assertNotNull(second);
            builders.submit(first, new RandomWorld.KnownLooks(), 2);
            builders.submit(second, new RandomWorld.KnownLooks(), 2);
            long now = System.nanoTime();
            Assertions.assertEquals(first.start(), builders.since(now));
            Assertions.assertTrue(finished.tryAcquire(2, 20, TimeUnit.SECONDS));
            for (int left = 2; left > 0; left--) {
                Assertions.assertEquals(left, builders.busy());
                BuildThreads.Built built = builders.poll();
                Assertions.assertNotNull(built);
                Assertions.assertNull(built.failure());
                Assertions.assertTrue(built.worked() > 0);
                builders.giveBack(built, 2);
            }
            Assertions.assertEquals(now, builders.since(now));
        }
    }

    /** One that fails, or that nobody wants any more, does not keep the map from being finished. */
    @Test
    void aPatchThatIsThrownAwayIsDrawnAgain() throws IOException {
        saveWorld();
        WorldDrawing map = open("map", new Memory());
        Flight old = map.takeOff(NextTask.of(map, LATER), 1);
        Assertions.assertNotNull(old);
        map.forgetFlights();
        Assertions.assertEquals(old.place(), NextTask.of(map, LATER).place());
        Assertions.assertFalse(map.land(old, old.build(this.builder, this.packer), null, 0, NO_NAMES));
        Flight failed = map.takeOff(NextTask.of(map, LATER), 1);
        Assertions.assertNotNull(failed);
        Assertions.assertFalse(map.land(failed, null, new IllegalStateException("made up by a test"), 0, NO_NAMES));
        Assertions.assertNotEquals(failed.place(), NextTask.of(map, LATER).place(), "it is left out");
        // Until something in it is another one
        this.world.fill(failed.place().x() * 256 + 100, 100, failed.place().z() * 256 + 100,
                failed.place().x() * 256 + 109, 120, failed.place().z() * 256 + 109, 7);
        map.redraw();
        drawAll(map);
        map.show(this.clock += 100_000, change -> { });
        compareFiles(map, 0);
    }

    private void compare(@NotNull WorldDrawing map, int round) throws IOException {
        List<String> files = compareFiles(map, round);
        Assertions.assertEquals(files, this.page.keySet().stream()
                .map(key -> key.level() + "/" + key.x() + "_" + key.z() + ".gz").sorted().toList());
        for (Map.Entry<PieceStore.Key, byte[]> file : this.page.entrySet()) {
            PieceStore.Key key = file.getKey();
            Assertions.assertArrayEquals(contentOf(map, "map", key.level() + "/" + key.x() + "_" + key.z() + ".gz"), file.getValue(), "the page's " + key);
        }
    }

    /** Compares with a map that was drawn only now, and returns the names of its files. */
    private @NotNull List<String> compareFiles(@NotNull WorldDrawing map, int round) throws IOException {
        String name = "fresh" + round;
        WorldDrawing fresh = open(name, new LiveChunks() {

            @Override
            public @NotNull Collection<ChunkPlace> changed() {
                return List.of();
            }

            @Override
            public @NotNull List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
                return MapUpdateTest.this.world.at(chunk.x(), chunk.z());
            }

            @Override
            public boolean holds(@NotNull ChunkPlace chunk) {
                return true;
            }
        });
        drawNow(fresh);
        fresh.show(LATER, change -> { });
        List<String> files = filesAndProps(fresh, name);
        Assertions.assertEquals(files, filesAndProps(map, "map"), "round " + round);
        for (String file : files) {
            Assertions.assertArrayEquals(contentOf(fresh, name, file), contentOf(map, "map", file), file + " in round " + round);
        }
        Assertions.assertArrayEquals(heights(fresh), heights(map));
        Assertions.assertEquals(withoutVersions(fresh), withoutVersions(map));
        return files;
    }

    /** All exact heights of the world, and some places beside it. */
    private static byte @NotNull [] heights(@NotNull WorldDrawing map) throws IOException {
        return Pack.unzip(map.ground().topsAt(IntStream.range(0, 64).mapToObj(i -> new GroundMap.Place(i % 8 - 4, i / 8 - 4))
                .toList()));
    }

    private static @NotNull List<String> withoutVersions(@NotNull WorldDrawing map) {
        return IntStream.rangeClosed(0, 11).boxed().flatMap(level -> map.store().filesOf(level).stream())
                .map(file -> file.key() + " " + file.pieces()).toList();
    }

    /** With the files of props as pages know them, though they lie in a single one. */
    private @NotNull List<String> filesAndProps(@NotNull WorldDrawing map, @NotNull String name) throws IOException {
        return Stream.concat(files(name).stream(), map.store().filesOf(PropWriter.LEVEL).stream().map(PieceStore.State::key)
                .map(key -> key.level() + "/" + key.x() + "_" + key.z() + ".gz")).sorted().toList();
    }

    private byte @NotNull [] contentOf(@NotNull WorldDrawing map, @NotNull String name, @NotNull String file) throws IOException {
        String[] parts = file.split("[/_.]");
        return Pack.unzip(parts[0].equals(String.valueOf(PropWriter.LEVEL))
                ? map.store().read(new PieceStore.Key(PropWriter.LEVEL, Integer.parseInt(parts[1]), Integer.parseInt(parts[2])), -1, -1).packed()
                : Files.readAllBytes(this.folder.resolve(name).resolve(file)));
    }

    private @NotNull List<String> files(@NotNull String map) throws IOException {
        Path from = this.folder.resolve(map);
        try (Stream<Path> all = Files.walk(from)) {
            return List.copyOf(all.filter(Files::isRegularFile).map(file -> from.relativize(file).toString())
                    .filter(file -> file.matches("\\d+/.*")).collect(Collectors.toCollection(TreeSet::new)));
        }
    }
}
