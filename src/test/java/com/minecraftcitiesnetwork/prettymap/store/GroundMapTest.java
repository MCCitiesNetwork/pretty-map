package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.city.Floating;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Execution(ExecutionMode.CONCURRENT)
class GroundMapTest {

    private static final int HIGH = 100;
    private static final long SEED = Long.getLong("prettymap.seed", 0);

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
        again.forgetLost();
        again.put(0, 0, land());
        again.draw();
        Assertions.assertArrayEquals(tops(ground), tops(again));
        Assertions.assertFalse(open(2).isLost(0, 0));
    }

    @Test
    void newLandNamesThePlacesInWhichItLies() throws IOException {
        GroundMap ground = open(2);
        ground.put(-1, 0, land());
        List<GroundMap.Place> places = ground.draw().tops().places();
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

    /** There are more heights in such a square than an int can count. */
    @Test
    void newsOfAHugeWorldSayWhereTheHeightIs() throws IOException {
        GroundMap ground = open(40);
        int last = 20 * GroundMap.STEP / Patch.SIZE - 1;
        short[] height = {HIGH};
        ground.put(last, last, new Patch.Ground(Patch.Ground.SPOTS - 1, Patch.Ground.SPOTS - 1, 1, height, new int[1], new long[1]));
        long size = ground.size();
        long[] roof = ground.draw().tops().heights().getFirst();
        Assertions.assertArrayEquals(new long[] {size * size - 1, HIGH / 2}, roof);
        Assertions.assertTrue(2 * size * size > Integer.MAX_VALUE);
        Assertions.assertEquals(HIGH + PatchBuilder.BOTTOM, ground.heightsAt(20 * GroundMap.STEP - 1, 20 * GroundMap.STEP - 1).roof());
    }

    @Test
    void whoeverAsksForTheSameHeightsGetsThoseOfNow() throws IOException {
        GroundMap ground = open(2);
        List<GroundMap.Place> places = List.of(new GroundMap.Place(0, 0));
        byte[] empty = ground.topsAt(places);
        ground.put(0, 0, land());
        ground.draw();
        byte[] now = ground.topsAt(List.copyOf(places));
        Assertions.assertFalse(Arrays.equals(empty, now));
        Assertions.assertSame(now, ground.topsAt(places), "packed once");
        for (int x = -2; x < 2; x++) {
            for (int z = -2; z < 2; z++) {
                ground.topsAt(List.of(new GroundMap.Place(x, z)));
            }
        }
        Assertions.assertArrayEquals(now, ground.topsAt(places), "also when it had to forget them");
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
        // Always the same: with nine holes around it, the height of a spot comes from many others, as at the edge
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

    /** Land that is read from its files again has to be the same as if all of it had stayed in memory. */
    @ParameterizedTest
    @CsvSource({"1, 60", "3, 60", "1000, 40"})
    void withLittleInMemoryAllFilesAreTheSame(int atOnce, int rounds) throws IOException {
        Random random = random(3);
        Path other = this.folder.resolve("other");
        PieceStore stores = new PieceStore(other);
        GroundMap few = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < 6; i++) {
                // Close together, so that many lie where files meet, also those of the last level
                GroundMap.Place place = new GroundMap.Place(random.nextInt(12) - 6, random.nextInt(12) - 6);
                if (random.nextInt(5) == 0) {
                    land.remove(place);
                    few.remove(place.x(), place.z());
                } else {
                    land.put(place, hills(random));
                    few.put(place.x(), place.z(), land.get(place));
                }
            }
            if (random.nextInt(3) > 0) {
                few.draw();
                Assertions.assertTrue(few.filesHere() <= atOnce, "what is written need not stay");
            }
            if (round % 5 == 4) {
                few.draw();
                stores.save();
                if (random.nextBoolean()) {
                    stores = new PieceStore(other);
                    few = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
                    Assertions.assertFalse(few.isChanged());
                }
                compareWithFresh(land, other, few);
            }
        }
    }

    /** More than is drawn in one go. New pieces then lie beside those that another go draws. */
    @ParameterizedTest
    @ValueSource(ints = {1, 32})
    void aDrawingOfManyFilesKnowsWhatLiesAroundEachPiece(int atOnce) throws IOException {
        Random random = random(atOnce);
        Path folder = this.folder.resolve("map");
        PieceStore stores = new PieceStore(folder);
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        int twice = 0;
        for (int round = 0; round < 4; round++) {
            for (int i = 0; i < 220; i++) {
                GroundMap.Place place = place(random, i);
                if (round > 1 && random.nextInt(3) == 0) {
                    land.remove(place);
                    map.remove(place.x(), place.z());
                } else {
                    land.put(place, hills(random));
                    map.put(place.x(), place.z(), land.get(place));
                }
            }
            List<PieceStore.Key> written = map.draw().files();
            Assertions.assertTrue(written.stream().filter(file -> file.level() == 3).count() > 64);
            compareWithPlain(land, folder);
            twice += written.size() - Set.copyOf(written).size();
            Assertions.assertTrue(map.filesHere() <= atOnce, "what is written need not stay");
        }
        Assertions.assertEquals(0, twice, "each file is written once in a drawing");
        stores.save();
        GroundMap again = new GroundMap(new PieceStore(folder), -GroundMap.STEP, -GroundMap.STEP, 2, atOnce);
        Assertions.assertFalse(again.isChanged());
        Assertions.assertArrayEquals(tops(again), tops(map));
    }

    /** Somewhere in 2 x 2 files of the last level, and every other one right beside the lines where files of all levels meet. */
    private static GroundMap.Place place(Random random, int i) {
        int along = random.nextInt(64) - 32;
        int beside = random.nextInt(i % 2 == 0 ? 2 : 64) - (i % 2 == 0 ? 1 : 32);
        return i % 4 < 2 ? new GroundMap.Place(along, beside) : new GroundMap.Place(beside, along);
    }

    private static void compareWithPlain(Map<GroundMap.Place, Patch.Ground> land, Path folder) throws IOException {
        Map<String, byte[]> expected = PlainGround.of(land, 2).files();
        for (int level = 3; level <= 6; level++) {
            String start = level + "/";
            Assertions.assertEquals(expected.keySet().stream().filter(name -> name.startsWith(start)).toList(), names(folder, level));
        }
        for (Map.Entry<String, byte[]> file : expected.entrySet()) {
            Assertions.assertArrayEquals(file.getValue(), Pack.unzip(Files.readAllBytes(folder.resolve(file.getKey()))), file.getKey());
        }
    }

    /** Whatever happened before, all files and heights have to be as if the same land was drawn in one go. */
    private void compareWithFresh(Map<GroundMap.Place, Patch.Ground> land, Path other, GroundMap map) throws IOException {
        Path fresh = Files.createTempDirectory(this.folder, "fresh");
        PieceStore store = new PieceStore(fresh);
        GroundMap once = new GroundMap(store, -GroundMap.STEP, -GroundMap.STEP, 2, 1000);
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : land.entrySet()) {
            once.put(one.getKey().x(), one.getKey().z(), one.getValue());
        }
        once.draw();
        Assertions.assertArrayEquals(tops(once), tops(map));
        Assertions.assertArrayEquals(Pack.unzip(once.rough()), Pack.unzip(map.rough()));
        compareFiles(fresh, other);
    }

    private static void compareFiles(Path expected, Path actual) throws IOException {
        for (int level = 3; level <= 6; level++) {
            Assertions.assertEquals(names(expected, level), names(actual, level));
            for (String name : names(expected, level)) {
                Assertions.assertArrayEquals(Pack.unzip(Files.readAllBytes(expected.resolve(name))), Pack.unzip(Files.readAllBytes(actual.resolve(name))), name);
            }
        }
    }

    private static List<String> names(Path folder, int level) throws IOException {
        if (Files.notExists(folder.resolve(String.valueOf(level)))) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder.resolve(String.valueOf(level)))) {
            return files.map(file -> level + "/" + file.getFileName()).sorted().toList();
        }
    }

    /**
     * The server may be killed before and after each file that a drawing writes. Whoever draws the map then draws those patches again that it
     * had not noted as drawn. Once all files of the finest level are there, that is not even needed.
     */
    @Test
    void aKillBetweenAnyTwoFilesLosesNothingAndDoublesNothing() throws IOException {
        Random random = random(8);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int i = 0; i < 40; i++) {
            land.put(new GroundMap.Place(random.nextInt(14) - 7, random.nextInt(14) - 7), hills(random));
        }
        Path before = this.folder.resolve("before");
        PieceStore stores = new PieceStore(before);
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : land.entrySet()) {
            map.put(one.getKey().x(), one.getKey().z(), one.getValue());
        }
        map.draw();
        stores.save();
        Path after = this.folder.resolve("after");
        copy(before, after);
        PieceStore changed = new PieceStore(after);
        map = new GroundMap(changed, -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        // New land, other land, and one that goes, so that a file goes with it
        Map<GroundMap.Place, Patch.Ground> news = new HashMap<>();
        for (GroundMap.Place place : List.of(new GroundMap.Place(-1, -1), new GroundMap.Place(0, 3), new GroundMap.Place(4, 4), new GroundMap.Place(9, -9))) {
            news.put(place, hills(random));
            map.put(place.x(), place.z(), news.get(place));
        }
        land.putAll(news);
        List<PieceStore.Key> written = map.draw().files();
        compareWithFresh(land, after, map);
        List<int[]> notes = new Journal(after.resolve("list.log"), 5).read();
        Assertions.assertEquals(written, notes.stream().map(note -> new PieceStore.Key(note[0], note[1], note[2])).toList(), "in this order");
        long finest = written.stream().filter(file -> file.level() == 3).count();
        Assertions.assertTrue(finest > 3 && written.size() > finest + 6);
        for (int done = 0; done <= written.size(); done++) {
            Path killed = killedAfter(done, before, after, notes);
            map = new GroundMap(new PieceStore(killed), -GroundMap.STEP, -GroundMap.STEP, 2, 4);
            for (GroundMap.Place place : land.keySet()) {
                // A new piece that was noted and is not in the file makes that file pass for a broken one
                if (done < finest && news.containsKey(place) || map.isLost(place.x(), place.z())) {
                    map.put(place.x(), place.z(), land.get(place));
                }
            }
            map.forgetLost();
            map.draw();
            compareWithFresh(land, killed, map);
        }
    }

    /** The map as it is on the disk when so many files have come there. Of every other one only the note has. */
    private Path killedAfter(int done, Path before, Path after, List<int[]> notes) throws IOException {
        Path killed = this.folder.resolve("killed" + done);
        copy(before, killed);
        for (int[] note : notes.subList(0, done)) {
            String name = note[0] + "/" + note[1] + "_" + note[2] + ".gz";
            Files.createDirectories(killed.resolve(name).getParent());
            Files.copy(after.resolve(name), killed.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        }
        Journal journal = new Journal(killed.resolve("list.log"), 5);
        for (int[] note : notes.subList(0, Math.min(notes.size(), done + done % 2))) {
            journal.add(note);
        }
        return killed;
    }

    /** Some files wait then until their own land is drawn, and those beside them are on the disk already. */
    @Test
    void aKillInTheMiddleOfALargeDrawingLosesNothing() throws IOException {
        Random random = random(6);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        Path before = this.folder.resolve("before");
        PieceStore stores = new PieceStore(before);
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        for (int i = 0; i < 200; i++) {
            GroundMap.Place place = place(random, i);
            land.put(place, hills(random));
            map.put(place.x(), place.z(), land.get(place));
        }
        map.draw();
        stores.save();
        Path after = this.folder.resolve("after");
        copy(before, after);
        map = new GroundMap(new PieceStore(after), -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        Map<GroundMap.Place, Patch.Ground> news = new HashMap<>();
        for (int i = 0; i < 200; i++) {
            GroundMap.Place place = place(random, i);
            news.put(place, hills(random));
            map.put(place.x(), place.z(), news.get(place));
        }
        land.putAll(news);
        int count = map.draw().files().size();
        List<int[]> notes = new Journal(after.resolve("list.log"), 5).read();
        Assertions.assertEquals(count, notes.size());
        for (int done = 1; done < count; done += count / 9) {
            Path killed = killedAfter(done, before, after, notes);
            map = new GroundMap(new PieceStore(killed), -GroundMap.STEP, -GroundMap.STEP, 2, 4);
            for (GroundMap.Place place : land.keySet()) {
                if (news.containsKey(place) || map.isLost(place.x(), place.z())) {
                    map.put(place.x(), place.z(), land.get(place));
                }
            }
            map.forgetLost();
            map.draw();
            compareWithPlain(land, killed);
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Files.copy(file, to.resolve(from.relativize(file).toString()));
            }
        }
    }

    /** All that the coarser levels hold is in the finest one as well, so none of this may ever be seen. */
    @ParameterizedTest
    @ValueSource(ints = {4, 5, 6})
    void aCoarseFileThatIsBrokenOrGoneIsMadeAgain(int level) throws IOException {
        Random random = random(level);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        PieceStore stores = new PieceStore(this.folder.resolve("map"));
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, 2);
        for (int i = 0; i < 60; i++) {
            GroundMap.Place place = new GroundMap.Place(random.nextInt(20) - 10, random.nextInt(20) - 10);
            land.put(place, hills(random));
            map.put(place.x(), place.z(), land.get(place));
        }
        map.draw();
        for (boolean isGone : new boolean[] {false, true}) {
            map.relax();
            for (String name : names(this.folder.resolve("map"), level)) {
                if (isGone) {
                    Files.delete(this.folder.resolve("map").resolve(name));
                } else {
                    Files.write(this.folder.resolve("map").resolve(name), new byte[] {1, 2, 3});
                }
            }
            // In the middle, where files of all levels meet
            for (int k = 0; k < 4; k++) {
                GroundMap.Place place = new GroundMap.Place(-(k & 1), -(k >> 1));
                land.put(place, hills(random));
                map.put(place.x(), place.z(), land.get(place));
            }
            map.draw();
            Assertions.assertFalse(map.hasLost());
            compareWithFresh(land, this.folder.resolve("map"), map);
        }
    }

    /** A power cut can leave a file with its full length and zeros at its end. Older versions then packed it again, as one with nothing in it. */
    @ParameterizedTest
    @ValueSource(ints = {3, 4, 5, 6})
    void aFileThatEndsInZerosCountsAsBroken(int level) throws IOException {
        Random random = random(level);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int i = 0; i < 2; i++) {
            land.put(new GroundMap.Place(i, 0), hills(random));
        }
        GroundMap map = open(2);
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : land.entrySet()) {
            map.put(one.getKey().x(), one.getKey().z(), one.getValue());
        }
        map.draw();
        this.store.save();
        Path file = this.folder.resolve(level + "/0_0.gz");
        byte[] content = Files.readAllBytes(file);
        Arrays.fill(content, Math.max(content.length / 2, content.length - 4096), content.length, (byte) 0);
        for (byte[] broken : List.of(content, Pack.zip(new byte[0]))) {
            Files.write(file, broken);
            map = open(2);
            for (Map.Entry<GroundMap.Place, Patch.Ground> one : land.entrySet()) {
                Assertions.assertEquals(level == 3, map.isLost(one.getKey().x(), one.getKey().z()));
                map.put(one.getKey().x(), one.getKey().z(), one.getValue());
                map.touch(one.getKey().x(), one.getKey().z());
            }
            map.forgetLost();
            map.draw();
            compareWithPlain(land, this.folder);
            this.store.save();
        }
    }

    /** As when somebody deletes a folder. Each of them needs those beside it, and once that took too many calls within calls. */
    @Test
    void anyNumberOfBrokenFilesBesideEachOtherAreMadeAgain() throws Exception {
        Path folder = this.folder.resolve("map");
        int wide = 16;
        PieceStore stores = new PieceStore(folder);
        GroundMap map = new GroundMap(stores, 0, 0, wide / 4, 2);
        for (int i = 0; i < wide * wide; i++) {
            // A little land in each file of level 4
            short[] heights = new short[8 * 8];
            int[] colours = new int[heights.length];
            Arrays.fill(heights, (short) (HIGH + i));
            Arrays.fill(colours, i * 0x10101);
            map.put(i % wide * 8 + 3, i / wide * 8 + 3, new Patch.Ground(0, 0, 8, heights, colours, new long[heights.length]));
        }
        map.draw();
        map.relax();
        Path before = this.folder.resolve("before");
        copy(folder, before);
        for (String name : names(folder, 4)) {
            Files.delete(folder.resolve(name));
        }
        map.touch(3, 3);
        FutureTask<GroundMap.Drawn> drawing = new FutureTask<>(map::draw);
        new Thread(null, drawing, "small", 1 << 17).start();
        Assertions.assertEquals(wide * wide, drawing.get().files().stream().filter(file -> file.level() == 4).count());
        compareFiles(before, folder);
    }

    /** Nobody looks at the finer one otherwise, so this drawing has to write both. */
    @Test
    void aBrokenFileThatIsMadeOfAnotherBrokenOneBringsBothBack() throws IOException {
        Random random = random(7);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        GroundMap map = open(2);
        for (int i = 0; i < 2; i++) {
            GroundMap.Place place = new GroundMap.Place(i * 12, i * 12);
            land.put(place, hills(random));
            map.put(place.x(), place.z(), land.get(place));
        }
        map.draw();
        map.relax();
        Files.delete(this.folder.resolve("4/1_1.gz"));
        Files.delete(this.folder.resolve("5/0_0.gz"));
        map.touch(0, 0);
        map.draw();
        compareWithPlain(land, this.folder);
    }

    /** What it is made of or what lies beside it cannot be read just then. It must not pass for empty land after that. */
    @ParameterizedTest
    @CsvSource({"3/1_1.gz, 4/0_0.gz", "4/1_0.gz, 4/0_0.gz", "3/2_1.gz, 4/[01]_[01].gz", "3/2_2.gz, 4/[01]_[01].gz"})
    void brokenCoarseFilesWaitForThoseThatCannotBeOpened(String closed, String broken) throws IOException {
        Random random = random(4);
        this.store = new PieceStore(this.folder);
        GroundMap map = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int i = 0; i < 100; i++) {
            GroundMap.Place place = new GroundMap.Place(i % 10, i / 10);
            land.put(place, hills(random));
            map.put(place.x(), place.z(), land.get(place));
        }
        map.draw();
        map.relax();
        for (String name : names(this.folder, 4)) {
            if (name.matches(broken)) {
                Files.write(this.folder.resolve(name), new byte[] {1, 2, 3});
            }
        }
        Path file = this.folder.resolve(closed);
        Assumptions.assumeTrue(Files.getFileStore(file).supportsFileAttributeView("posix"));
        Files.setPosixFilePermissions(file, Set.of());
        Assumptions.assumeFalse(Files.isReadable(file), "somebody who may read everything");
        GroundMap.Place middle = new GroundMap.Place(2, 2);
        land.put(middle, hills(random));
        map.put(middle.x(), middle.z(), land.get(middle));
        for (int i = 0; i < 2; i++) {
            Assertions.assertThrows(IOException.class, map::draw);
            map.relax();
        }
        Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        map.draw();
        compareWithPlain(land, this.folder);
    }

    /** As they are after version 0.1.4 made a map larger. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void whenAllIsDrawnAnewFilesThatWereBehindAreRight(boolean isAtOnce) throws IOException {
        Random random = random(9);
        Path other = this.folder.resolve("map");
        PieceStore stores = new PieceStore(other);
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int i = 0; i < 30; i++) {
            land.put(new GroundMap.Place(random.nextInt(12) - 6, random.nextInt(12) - 6), hills(random));
        }
        List<Map.Entry<GroundMap.Place, Patch.Ground>> all = List.copyOf(land.entrySet());
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : all.subList(0, 15)) {
            map.put(one.getKey().x(), one.getKey().z(), one.getValue());
        }
        map.draw();
        copy(other, this.folder.resolve("behind"));
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : all.subList(15, all.size())) {
            map.put(one.getKey().x(), one.getKey().z(), one.getValue());
        }
        map.draw();
        stores.save();
        for (int level = 4; level <= 6; level++) {
            for (String name : names(this.folder.resolve("behind"), level)) {
                Files.copy(this.folder.resolve("behind").resolve(name), other.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        map = new GroundMap(new PieceStore(other), -GroundMap.STEP, -GroundMap.STEP, 2, 4);
        for (Map.Entry<GroundMap.Place, Patch.Ground> one : all) {
            map.put(one.getKey().x(), one.getKey().z(), one.getValue());
            map.touch(one.getKey().x(), one.getKey().z());
            Assertions.assertFalse(map.isChanged(), "the land is the same");
            if (isAtOnce) {
                map.draw();
            } else {
                Assertions.assertEquals(List.of(), map.drawChanged().files());
            }
        }
        map.draw();
        compareWithFresh(land, other, map);
    }

    /** Something else that waits to be drawn must not hide that this file is to be looked at. */
    @Test
    void aFileThatIsBehindIsDrawnWhileOtherLandIsNew() throws IOException {
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        GroundMap map = open(2);
        GroundMap.Place place = new GroundMap.Place(0, 0);
        GroundMap.Place elsewhere = new GroundMap.Place(20, 20);
        byte[] old = null;
        for (int i = 0; i < 2; i++) {
            old = i == 0 ? null : Files.readAllBytes(this.folder.resolve("4/0_0.gz"));
            land.put(place, hills(random(i)));
            map.put(place.x(), place.z(), land.get(place));
            map.draw();
        }
        this.store.save();
        Files.write(this.folder.resolve("4/0_0.gz"), old);
        map = open(2);
        Assertions.assertFalse(map.isChanged());
        land.put(elsewhere, hills(random(2)));
        for (GroundMap.Place one : List.of(elsewhere, place)) {
            map.put(one.x(), one.z(), land.get(one));
            map.touch(one.x(), one.z());
        }
        map.draw();
        compareWithPlain(land, this.folder);
    }

    /** Nobody asks for it a second time. */
    @Test
    void aFileThatIsBehindIsStillDrawnAfterADrawingThatFailed() throws IOException {
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        GroundMap map = open(2);
        GroundMap.Place place = new GroundMap.Place(0, 0);
        Path behind = this.folder.resolve("4/0_0.gz");
        byte[] old = null;
        for (int i = 0; i < 2; i++) {
            old = i == 0 ? null : Files.readAllBytes(behind);
            land.put(place, hills(random(i)));
            map.put(place.x(), place.z(), land.get(place));
            map.draw();
        }
        this.store.save();
        Files.write(behind, old);
        map = open(2);
        map.put(place.x(), place.z(), land.get(place));
        map.touch(place.x(), place.z());
        Path file = this.folder.resolve("5/0_0.gz");
        Assumptions.assumeTrue(Files.getFileStore(file).supportsFileAttributeView("posix"));
        Files.setPosixFilePermissions(file, Set.of());
        Assumptions.assumeFalse(Files.isReadable(file), "somebody who may read everything");
        Assertions.assertThrows(IOException.class, map::draw);
        Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        map.draw();
        compareWithPlain(land, this.folder);
    }

    /** The file beside it shows one row of it, and nothing says that this file is behind. */
    @Test
    void afterAKillTheFilesBesideANewOneAreDrawnToo() throws IOException {
        Path before = this.folder.resolve("before");
        PieceStore stores = new PieceStore(before);
        GroundMap map = new GroundMap(stores, -GroundMap.STEP, -GroundMap.STEP, 2);
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        for (int x = 3; x < 5; x++) {
            land.put(new GroundMap.Place(x, 0), hills(random(x)));
            map.put(x, 0, land.get(new GroundMap.Place(x, 0)));
        }
        map.draw();
        stores.save();
        Path after = this.folder.resolve("after");
        copy(before, after);
        map = new GroundMap(new PieceStore(after), -GroundMap.STEP, -GroundMap.STEP, 2);
        land.put(new GroundMap.Place(3, 0), hills(random(5)));
        map.put(3, 0, land.get(new GroundMap.Place(3, 0)));
        List<PieceStore.Key> written = map.draw().files();
        Assertions.assertEquals(List.of(new PieceStore.Key(3, 0, 0), new PieceStore.Key(3, 1, 0)), written.subList(0, 2));
        // Only the first one came to the disk
        Path killed = killedAfter(1, before, after, new Journal(after.resolve("list.log"), 5).read().subList(0, 1));
        map = new GroundMap(new PieceStore(killed), -GroundMap.STEP, -GroundMap.STEP, 2);
        map.draw();
        compareWithPlain(land, killed);
    }

    @Test
    void whenAFileCannotBeOpenedPagesHearOfAllLater() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        ground.put(0, 0, land());
        ground.draw();
        ground.relax();
        Path file = this.folder.resolve("5/0_0.gz");
        Assumptions.assumeTrue(Files.getFileStore(file).supportsFileAttributeView("posix"));
        Files.setPosixFilePermissions(file, Set.of());
        Assumptions.assumeFalse(Files.isReadable(file), "somebody who may read everything");
        ground.put(1, 0, land());
        byte[] tops = tops(ground);
        Assertions.assertThrows(IOException.class, ground::draw);
        Assertions.assertTrue(ground.isChanged());
        Assertions.assertArrayEquals(tops, tops(ground), "nothing has changed");
        Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        // Now one of the last ones cannot be written, when others are already
        Path folder = this.folder.resolve("6");
        Files.setPosixFilePermissions(folder, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));
        Assertions.assertThrows(IOException.class, ground::draw);
        Files.setPosixFilePermissions(folder, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        GroundMap.Drawn drawn = ground.draw();
        Assertions.assertEquals(Set.of(3, 4, 5, 6), drawn.files().stream().map(PieceStore.Key::level).collect(Collectors.toSet()));
        Assertions.assertFalse(drawn.tops().isEmpty());
        compareWithFresh(Map.of(new GroundMap.Place(0, 0), land(), new GroundMap.Place(1, 0), land()), this.folder, ground);
        Assertions.assertTrue(ground.draw().files().isEmpty(), "each once");
    }

    @Test
    void whatIsDrawnTheSameAgainDoesNotStayInMemory() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 6; i++) {
                ground.put(i * 4 - 12, 0, land());
            }
            Assertions.assertEquals(round == 0, ground.isChanged());
            Assertions.assertEquals(round == 0 ? 6 : 2, ground.filesHere());
            ground.draw();
        }
        ground.relax();
        Assertions.assertEquals(0, ground.filesHere());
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

    /** Once it is written as empty land, no start finds out any more that something was there. */
    @Test
    void lostLandIsNotWrittenBeforeSomebodyKnowsOfIt() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        ground.put(0, 0, land());
        ground.put(4, 0, land());
        ground.draw();
        this.store.save();
        ground.relax();
        Files.write(this.folder.resolve("3/0_0.gz"), new byte[] {1, 2, 3});
        ground.put(5, 0, land());
        Assertions.assertFalse(ground.hasLost());
        // So close to the broken file that it is needed, too
        ground.put(4, 1, land());
        List<PieceStore.Key> written = ground.draw().files();
        Assertions.assertTrue(ground.isLost(0, 0));
        Assertions.assertEquals(List.of(), written);
        Assertions.assertTrue(open(2).isLost(0, 0), "after a kill");
        ground.forgetLost();
        ground.put(0, 0, land());
        Assertions.assertFalse(ground.draw().files().isEmpty());
        compareWithPlain(Map.of(new GroundMap.Place(0, 0), land(), new GroundMap.Place(4, 0), land(),
                new GroundMap.Place(5, 0), land(), new GroundMap.Place(4, 1), land()), this.folder);
    }

    /** The patch is drawn again and is empty by now. So the heights of before must not stay. */
    @Test
    void lostLandThatIsNotThereAnyMoreHasNoHeights() throws IOException {
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        ground.put(0, 0, land());
        ground.put(4, 0, land());
        ground.draw();
        ground.relax();
        Files.write(this.folder.resolve("3/0_0.gz"), new byte[] {1, 2, 3});
        ground.put(4, 1, land());
        ground.draw();
        Assertions.assertTrue(ground.isLost(0, 0));
        ground.forgetLost();
        int spots = Patch.Ground.SPOTS * Patch.Ground.SPOTS;
        ground.put(0, 0, new Patch.Ground(0, 0, Patch.Ground.SPOTS, new short[spots], new int[spots], new long[spots]));
        ground.draw();
        compareWithFresh(Map.of(new GroundMap.Place(4, 0), land(), new GroundMap.Place(4, 1), land()), this.folder, ground);
    }

    /** All that it held is in memory, so nobody needs the file. */
    @Test
    void aFileThatBreaksWhileItsLandIsInMemoryIsWrittenAnew() throws IOException {
        Map<GroundMap.Place, Patch.Ground> land = new HashMap<>();
        this.store = new PieceStore(this.folder);
        GroundMap ground = new GroundMap(this.store, -GroundMap.STEP, -GroundMap.STEP, 2, 1);
        for (int i = 0; i < 2; i++) {
            land.put(new GroundMap.Place(i, 0), hills(random(i)));
            ground.put(i, 0, land.get(new GroundMap.Place(i, 0)));
            if (i == 0) {
                ground.draw();
            }
        }
        Files.write(this.folder.resolve("3/0_0.gz"), new byte[] {1, 2, 3});
        ground.draw();
        Assertions.assertFalse(ground.hasLost());
        compareWithPlain(land, this.folder);
    }

    private static Random random(int number) {
        return new Random(SEED + number);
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
