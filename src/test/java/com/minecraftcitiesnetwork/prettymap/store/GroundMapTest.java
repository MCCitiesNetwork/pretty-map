package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Execution(ExecutionMode.CONCURRENT)
class GroundMapTest {

    private static final int HIGH = 100;

    @TempDir
    private Path folder;
    private PieceStore store;

    @Test
    void aSmallWorldInALargeSquareIsTheSameAfterAStart() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        Assertions.assertFalse(ground.draw().files().isEmpty());
        this.store.save();
        byte[] tops = tops(ground);
        int size = ground.size();
        Assertions.assertEquals(size * size * 2, tops.length);
        int spot = size / 2 * size + size / 2 - Patch.Ground.SPOTS;
        Assertions.assertEquals(HIGH / 2, tops[spot]);
        Assertions.assertEquals(0, tops[spot - 1], "beside the land");
        Assertions.assertEquals(HIGH / 2, tops[size * size + spot + 8 * size + 8], "the ground around it");

        GroundMap again = open(2);
        Assertions.assertArrayEquals(tops, tops(again));
        again.touch(-1, 0);
        Assertions.assertTrue(again.draw().files().isEmpty(), "the same files");
    }

    @Test
    void theSmallFilesSayTheSameAsTheLargeOne() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        ground.draw();
        byte[] tops = tops(ground);
        byte[] rough = Pack.unzip(ground.rough());
        int size = ground.size();
        int wide = size / 8;
        Assertions.assertEquals(wide * wide * 2, rough.length);
        byte[] expected = new byte[rough.length];
        Arrays.fill(expected, wide * wide, expected.length, (byte) 255);
        for (int i = 0; i < tops.length; i++) {
            int plane = i / (size * size);
            int at = (plane * wide + i / size % size / 8) * wide + i % size / 8;
            expected[at] = (byte) (plane == 0 ? Math.max(expected[at] & 255, tops[i] & 255)
                    : Math.min(expected[at] & 255, tops[i] & 255));
        }
        Assertions.assertArrayEquals(expected, rough);

        byte[] both = Pack.unzip(ground.topsAt(List.of(new GroundMap.Place(size / 128, 0), new GroundMap.Place(-1, 0))));
        Assertions.assertEquals(2 * 2 * 64 * 64, both.length);
        int corner = size / 2 * size + size / 2 - 64;
        for (int i = 0; i < 64 * 64; i++) {
            int spot = corner + i / 64 * size + i % 64;
            Assertions.assertEquals(0, both[i], "beside the map");
            Assertions.assertEquals(tops[spot], both[2 * 64 * 64 + i]);
            Assertions.assertEquals(tops[size * size + spot], both[3 * 64 * 64 + i]);
        }
    }

    @Test
    void whatFloatsIsThereAgainAfterAStart() throws IOException {
        GroundMap ground = open(2);
        Patch.Ground land = land();
        land.floating()[0] = Floating.of(200, 190, 0xffffff);
        land.floating()[1] = Floating.of(210, 180, 0xffffff);
        ground.put(0, 0, land);
        ground.draw();
        this.store.save();
        GroundMap again = open(2);
        byte[] tops = tops(again);
        int spot = again.size() / 2 * again.size() + again.size() / 2;
        Assertions.assertEquals(200 / 2, tops[spot]);
        Assertions.assertEquals(210 / 2, tops[spot + 1] & 255);
        Assertions.assertEquals(HIGH / 2, tops[spot + 2]);
        Assertions.assertArrayEquals(tops(ground), tops);
        again.touch(0, 0);
        Assertions.assertTrue(again.draw().files().isEmpty(), "the same files");
        again.put(0, 0, land());
        Assertions.assertFalse(again.draw().files().isEmpty(), "it is gone");
    }

    /** Mountains and what floats above them are higher than one byte can say. */
    @Test
    void whatIsVeryHighIsThereAgainAfterAStart() throws IOException {
        GroundMap ground = open(2);
        Patch.Ground land = land();
        land.heights()[0] = 370;
        land.floating()[1] = Floating.of(380, 376, 0xffffff);
        ground.put(0, 0, land);
        ground.draw();
        this.store.save();
        GroundMap again = open(2);
        byte[] tops = tops(again);
        int spot = again.size() / 2 * again.size() + again.size() / 2;
        Assertions.assertEquals(370 / 2, tops[spot] & 255);
        Assertions.assertEquals(380 / 2, tops[spot + 1] & 255);
        Assertions.assertArrayEquals(tops(ground), tops);
        again.touch(0, 0);
        Assertions.assertTrue(again.draw().files().isEmpty(), "the same files");
    }

    @Test
    void aHeightIsWhatTheMapShowsThere() throws IOException {
        GroundMap ground = open(2);
        Assertions.assertNull(ground.heightsAt(8, 8), "nothing is drawn yet");
        Patch.Ground land = land();
        land.heights()[0] = 91;
        land.heights()[10 * Patch.Ground.SPOTS + 10] = 141;
        land.floating()[1] = Floating.of(200, 190, 0xffffff);
        ground.put(0, 0, land);
        ground.draw();
        this.store.save();
        for (GroundMap each : List.of(ground, open(2))) {
            Assertions.assertEquals(new Heights(HIGH - 64, 140 - 64), each.heightsAt(80, 87), "a house");
            Assertions.assertEquals(new Heights(HIGH - 64, HIGH - 64), each.heightsAt(88, 87), "beside it");
            // Most of what is around these is not drawn
            Assertions.assertEquals(new Heights(90 - 64, 90 - 64), each.heightsAt(7, 0), "a pit at the edge");
            Assertions.assertEquals(new Heights(HIGH - 64, 200 - 64), each.heightsAt(8, 0), "under a plane at the edge");
            Assertions.assertNull(each.heightsAt(-1, 0), "beside the land");
            for (int far : new int[] {Integer.MIN_VALUE, Integer.MAX_VALUE, -GroundMap.STEP - 1, GroundMap.STEP}) {
                Assertions.assertNull(each.heightsAt(far, 0));
                Assertions.assertNull(each.heightsAt(0, far));
            }
        }
    }

    @Test
    void aLargerSquareAndOneElsewhereHaveTheSameLand() throws IOException {
        GroundMap ground = open(2);
        ground.put(1, 1, land());
        ground.put(3, 2, land());
        ground.draw();
        this.store.save();
        for (GroundMap other : List.of(open(4), new GroundMap(new PieceStore(this.folder), 0, -GroundMap.STEP, 2))) {
            Assertions.assertEquals(ground.heightsAt(3 * 256 + 100, 2 * 256 + 100), other.heightsAt(3 * 256 + 100, 2 * 256 + 100));
            other.touch(3, 2);
            Assertions.assertTrue(other.draw().files().isEmpty(), "the same files");
        }
        Assertions.assertNull(new GroundMap(new PieceStore(this.folder), 0, 0, 1).heightsAt(-100, 100), "beside it");
    }

    /** Files are written from fine to coarse, and a kill may come in between. */
    @Test
    void coarseFilesThatAreBehindAreFoundAfterAKill() throws IOException {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.draw();
        this.store.save();
        Path coarse = this.folder.resolve("4/0_0.gz");
        byte[] before = Files.readAllBytes(coarse);
        Patch.Ground high = land();
        Arrays.fill(high.heights(), (short) (HIGH + 50));
        ground.put(0, 0, high);
        ground.draw();
        byte[] after = Pack.unzip(Files.readAllBytes(coarse));
        Files.write(coarse, before);
        GroundMap again = open(2);
        Assertions.assertTrue(again.isChanged());
        again.draw();
        Assertions.assertArrayEquals(after, Pack.unzip(Files.readAllBytes(coarse)));
    }

    @Test
    void landWhoseFileIsBrokenIsLost() throws IOException {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.put(5, 0, land());
        ground.draw();
        this.store.save();
        Files.write(this.folder.resolve("3/0_0.gz"), new byte[] {1, 2, 3});
        GroundMap again = open(2);
        Assertions.assertTrue(again.isLost(0, 0));
        Assertions.assertFalse(again.isLost(5, 0));
        Assertions.assertNotNull(again.heightsAt(5 * 256, 0));
        again.put(0, 0, land());
        again.draw();
        Assertions.assertArrayEquals(tops(ground), tops(again));
        Assertions.assertFalse(open(2).isLost(0, 0));
    }

    @Test
    void newLandNamesThePlacesInWhichItLies() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        List<GroundMap.Place> places = ground.placesOf(ground.draw().tops());
        // A patch is as wide as a place, and what lies around it is ground for the heights close to it
        Assertions.assertTrue(places.contains(new GroundMap.Place(-1, 0)), places.toString());
        for (int z = -2; z <= 2; z++) {
            for (int x = -3; x <= 2; x++) {
                GroundMap.Place place = new GroundMap.Place(x, z);
                boolean isOther = !Arrays.equals(new byte[2 * 64 * 64], Pack.unzip(ground.topsAt(List.of(place))));
                Assertions.assertEquals(isOther, places.contains(place), place.toString());
            }
        }
        Assertions.assertEquals(places.size(), Set.copyOf(places).size(), "each once");
    }

    @Test
    void manyWhoAskForRoughHeightsAtOnceGetTheSame() throws Exception {
        GroundMap ground = open(2);
        ground.put(0, 0, land());
        ground.draw();
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            List<Callable<byte[]>> all = Collections.nCopies(50, ground::rough);
            Set<byte[]> different = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Future<byte[]> one : threads.invokeAll(all)) {
                different.add(one.get());
            }
            Assertions.assertEquals(1, different.size(), "packed once");
        }
    }

    /** Plugins ask at any time. They may get the land from before or after a change, but nothing in between. */
    @Test
    void whoAsksWhileTheLandChangesGetsWhatThereWasOrWhatThereIs() throws Exception {
        GroundMap ground = open(2);
        Patch.Ground low = hills(new Random(5));
        Patch.Ground high = hills(new Random(6));
        List<byte[]> tops = new ArrayList<>();
        List<List<Heights>> heights = new ArrayList<>();
        List<byte[]> rough = new ArrayList<>();
        List<GroundMap.Place> place = List.of(new GroundMap.Place(0, 0));
        for (Patch.Ground each : List.of(low, high)) {
            ground.put(0, 0, each);
            ground.draw();
            tops.add(Pack.unzip(ground.topsAt(place)));
            rough.add(Pack.unzip(ground.rough()));
            heights.add(IntStream.range(0, 1024).mapToObj(i -> ground.heightsAt(i % 32 * 8, i / 32 * 8)).toList());
        }
        AtomicBoolean isDone = new AtomicBoolean();
        try (ExecutorService threads = Executors.newFixedThreadPool(3)) {
            List<Future<Integer>> readers = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                int kind = k;
                readers.add(threads.submit(() -> {
                    int asked = 0;
                    while (!isDone.get() || asked == 0) {
                        // Away from the edge, where a height comes from many others
                        int spot = 32 * (12 + asked / 8 % 8) + 12 + asked % 8;
                        if (kind == 0) {
                            Heights now = ground.heightsAt(spot % 32 * 8, spot / 32 * 8);
                            Assertions.assertTrue(heights.stream().anyMatch(one -> Objects.equals(one.get(spot), now)), "a height");
                        } else {
                            byte[] now = Pack.unzip(kind == 1 ? ground.topsAt(place) : ground.rough());
                            Assertions.assertTrue((kind == 1 ? tops : rough).stream().anyMatch(one -> Arrays.equals(one, now)), "a file");
                        }
                        asked++;
                    }
                    return asked;
                }));
            }
            try {
                for (int i = 0; i < 300; i++) {
                    ground.put(0, 0, i % 2 == 0 ? low : high);
                    ground.draw();
                }
            } finally {
                isDone.set(true);
            }
            for (Future<Integer> reader : readers) {
                Assertions.assertTrue(reader.get() > 0);
            }
        }
    }

    /**
     * Land that is read from its files again has to be the same as if it had stayed in memory. With room for only one file
     * a start takes very long, as nearly every spot at an edge reads another one, so that is tried without any.
     */
    @ParameterizedTest
    @CsvSource({"1, 8", "2, 40"})
    void withLittleInMemoryAllFilesAreTheSame(int atOnce, int rounds) throws IOException {
        Random random = new Random(3);
        Path other = this.folder.resolve("other");
        PieceStore stores = new PieceStore(other);
        GroundMap all = open(2);
        GroundMap few = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < 6; i++) {
                // Close together, so that many lie where files meet
                int x = random.nextInt(12) - 6;
                int z = random.nextInt(12) - 6;
                if (random.nextInt(5) == 0) {
                    all.remove(x, z);
                    few.remove(x, z);
                } else {
                    Patch.Ground land = hills(random);
                    all.put(x, z, land);
                    few.put(x, z, land);
                }
            }
            if (random.nextInt(3) > 0) {
                GroundMap.Drawn drawn = few.draw();
                Assertions.assertEquals(all.draw().files(), drawn.files());
                Assertions.assertTrue(few.filesHere() <= atOnce, "what is written need not stay");
            }
            Assertions.assertArrayEquals(tops(all), tops(few));
            if (round % 15 == 14) {
                all.draw();
                few.draw();
                this.store.save();
                stores.save();
                few = new GroundMap(new PieceStore(other), -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
                Assertions.assertArrayEquals(tops(all), tops(few), "after a start");
                stores = new PieceStore(other);
                few = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
            }
        }
        all.draw();
        few.draw();
        for (int level = 3; level <= 6; level++) {
            Assertions.assertFalse(this.store.filesOf(level).isEmpty());
            Assertions.assertEquals(this.store.filesOf(level).stream().map(PieceStore.State::key).toList(),
                    stores.filesOf(level).stream().map(PieceStore.State::key).toList());
            for (PieceStore.State file : this.store.filesOf(level)) {
                String name = level + "/" + file.key().x() + "_" + file.key().z() + ".gz";
                Assertions.assertArrayEquals(Pack.unzip(Files.readAllBytes(this.folder.resolve(name))), Pack.unzip(Files.readAllBytes(other.resolve(name))), name);
            }
        }
    }

    @Test
    void whatIsNotWrittenYetStaysInMemory() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        for (int i = 0; i < 5; i++) {
            ground.put(i * 4, 0, land());
        }
        Assertions.assertEquals(5, ground.filesHere());
        ground.draw();
        Assertions.assertEquals(1, ground.filesHere());
    }

    @Test
    void aFileThatBreaksLaterIsLostLandAndNotEmptyLand() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        ground.put(0, 0, land());
        ground.put(8, 8, land());
        ground.draw();
        Path file = this.folder.resolve("3/0_0.gz");
        Assertions.assertFalse(ground.hasLost());
        Files.write(file, new byte[] {1, 2, 3});
        ground.put(1, 0, land());
        Assertions.assertTrue(ground.hasLost());
        Assertions.assertTrue(ground.isLost(0, 0));
        Assertions.assertFalse(ground.isLost(8, 8));
        ground.forgetLost();
        Assertions.assertFalse(ground.isLost(0, 0));
        // As whoever draws the map does then
        ground.put(0, 0, land());
        ground.draw();
        Assertions.assertFalse(open(2).hasLost());
    }

    @Test
    void aFileThatCannotBeOpenedForAMomentIsKept() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        ground.put(0, 0, land());
        ground.put(8, 8, land());
        ground.draw();
        Path file = this.folder.resolve("3/0_0.gz");
        Assumptions.assumeTrue(Files.getFileStore(file).supportsFileAttributeView("posix"));
        Files.setPosixFilePermissions(file, Set.of());
        Assumptions.assumeFalse(Files.isReadable(file), "somebody who may read everything");
        Assertions.assertThrows(IOException.class, () -> ground.put(1, 0, land()));
        Assertions.assertFalse(ground.hasLost());
        Assertions.assertFalse(ground.isChanged());
        Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        ground.put(1, 0, land());
        ground.draw();
        Assertions.assertNotNull(open(2).heightsAt(0, 0));
        Assertions.assertNotNull(open(2).heightsAt(256, 0));
    }

    private static Patch.Ground hills(Random random) {
        Patch.Ground land = land();
        for (int i = 0; i < land.heights().length; i++) {
            boolean isThere = random.nextInt(20) > 0;
            land.heights()[i] = (short) (isThere ? HIGH + random.nextInt(60) : 0);
            land.colours()[i] = isThere ? random.nextInt(1 << 24) : 0;
            land.floating()[i] = isThere && random.nextInt(8) == 0 ? Floating.of(300, 280 + random.nextInt(10), random.nextInt(1 << 24)) : 0;
        }
        return land;
    }

    /** The exact heights of all places, row by row: first the roofs, then the ground. */
    private static byte[] tops(GroundMap ground) throws IOException {
        int size = ground.size();
        int wide = size / 64;
        byte[] all = new byte[size * size * 2];
        for (int i = 0; i < wide * wide; i++) {
            GroundMap.Place place = new GroundMap.Place(i % wide - wide / 2, i / wide - wide / 2);
            byte[] tile = Pack.unzip(ground.topsAt(List.of(place)));
            for (int row = 0; row < 128; row++) {
                System.arraycopy(tile, row * 64, all, (row / 64 * size + i / wide * 64 + row % 64) * size + i % wide * 64, 64);
            }
        }
        return all;
    }

    private GroundMap open(int steps) throws IOException {
        this.store = new PieceStore(this.folder);
        return new GroundMap(this.store, -steps / 2 * GroundMap.STEP,
                -steps / 2 * GroundMap.STEP, steps);
    }

    private static Patch.Ground land() {
        short[] heights = new short[Patch.Ground.SPOTS * Patch.Ground.SPOTS];
        int[] colours = new int[heights.length];
        Arrays.fill(heights, (short) HIGH);
        Arrays.fill(colours, 0x336699);
        return new Patch.Ground(0, 0, Patch.Ground.SPOTS, heights, colours, new long[heights.length]);
    }
}
