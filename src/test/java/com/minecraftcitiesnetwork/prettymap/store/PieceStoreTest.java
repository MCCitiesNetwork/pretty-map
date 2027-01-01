package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PieceStoreTest {

    private static final PieceStore.Key NEAR = new PieceStore.Key(0, 0, 0);
    private static final PieceStore.Key SHARED = new PieceStore.Key(2, 0, 0);
    private static final PieceStore.Key FAR = new PieceStore.Key(3, 0, 0);

    @TempDir
    private Path folder;

    private static @NotNull List<Piece> patch(int x, int z, int content) {
        ByteBuffer bytes = ByteBuffer.wrap(new byte[] {1, 0, (byte) content, 0});
        return List.of(new Piece(0, x * 4, z * 4, bytes), new Piece(2, x, z, bytes));
    }

    private static boolean isSqueezed(@NotNull Path file) throws IOException {
        return Packer.isPacked(Files.readAllBytes(file), Packer.SQUEEZED);
    }

    private static void tidyAll(@NotNull PieceStore store) throws IOException {
        while (store.tidy(Long.MAX_VALUE)) {
            // A few milliseconds each time
        }
    }

    /** So many numbers that packing them takes many steps. */
    private static @NotNull List<Piece> large(int seed) {
        Random random = new Random(seed);
        byte[] content = new byte[400_000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (i > 5000 && random.nextInt(4) > 0 ? content[i - 4000 - random.nextInt(3)] : random.nextInt(30));
        }
        return List.of(new Piece(3, 0, 0, ByteBuffer.wrap(content)));
    }

    @Test
    void onlyFilesWithOtherContentAreReported() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(Set.of(NEAR, SHARED), Set.copyOf(store.put(patch(0, 0, 1))));
        Assertions.assertTrue(store.put(patch(0, 0, 1)).isEmpty());
        int version = store.stateOf(NEAR).version();
        Assertions.assertEquals(2, store.put(patch(0, 0, 2)).size());
        Assertions.assertTrue(store.stateOf(NEAR).version() > version);
    }

    /** After a power cut the end of the journal may be zeros, which must not pass for a note that the file in the middle of the map is gone. */
    @Test
    void zerosInTheJournalSayNothing() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        PieceStore.State before = store.stateOf(NEAR);
        Files.write(this.folder.resolve("list.log"), new byte[2 * 5 * 4], StandardOpenOption.APPEND);
        store = new PieceStore(this.folder);
        Assertions.assertEquals(before, store.stateOf(NEAR));
        Assertions.assertEquals(Set.of(NEAR, SHARED), store.unsure());
    }

    /** Then nobody knows which versions were given out, and browsers keep them. */
    @Test
    void afterAJournalOfNothingButZerosNoVersionIsUsedAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.save();
        store.put(patch(0, 0, 2));
        Path notes = this.folder.resolve("list.log");
        Files.write(notes, new byte[(int) Files.size(notes)]);
        PieceStore again = new PieceStore(this.folder);
        again.put(patch(0, 0, 3));
        Assertions.assertTrue(again.stateOf(NEAR).version() > store.version());
    }

    /** Nobody knows then what is on the disk. */
    @Test
    void afterAFailureTheSameIsWrittenAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        Path inTheWay = Files.createDirectory(this.folder.resolve("0/" + NEAR.x() + "_" + NEAR.z() + ".gz.new"));
        Assertions.assertThrows(IOException.class, () -> store.put(patch(0, 0, 2)));
        Files.delete(inTheWay);
        int version = store.stateOf(NEAR).version();
        Assertions.assertTrue(store.put(patch(0, 0, 1)).contains(NEAR));
        Assertions.assertTrue(store.stateOf(NEAR).version() > version);
    }

    @Test
    void theFirstFilesOfALevelAreThoseOfNow() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        for (int i = 1; i <= 5; i++) {
            store.put(patch(i, 2 - i, i));
            store.put(patch(1, 1, i));
            for (int most = 1; most < 9; most += 3) {
                Assertions.assertEquals(store.filesOf(0).stream().limit(most).toList(), store.firstOf(0, most));
                Assertions.assertSame(store.firstOf(0, most), store.firstOf(0, most), "not looked for twice");
            }
        }
        store.remove(store.filesOf(0).getFirst().key(), 15);
        Assertions.assertEquals(store.filesOf(0).stream().limit(4).toList(), store.firstOf(0, 4));
    }

    @Test
    void neighboursInTheSameFileStay() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(patch(1, 1, 2));
        Assertions.assertEquals(0b1001, store.stateOf(SHARED).pieces());
    }

    private static boolean putWhole(@NotNull PieceStore store, int content) throws IOException {
        ByteBuffer piece = ByteBuffer.wrap(new byte[] {1, 2, 3, (byte) content});
        return store.put(FAR, new ByteBuffer[] {piece, null, piece, null});
    }

    @Test
    void aBrokenFileIsReplacedByAWholeOne() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        putWhole(store, 1);
        putWhole(store, 2);
        int version = store.stateOf(FAR).version();
        Files.write(this.folder.resolve("3/0_0.gz"), new byte[] {1, 2, 3});
        // Also when it is the same as before, as somebody may have got the broken one
        Assertions.assertTrue(putWhole(store, 2));
        PieceStore.State now = store.stateOf(FAR);
        Assertions.assertTrue(now.version() > version);
        Assertions.assertEquals(2, Pack.unzip(Files.readAllBytes(this.folder.resolve("3/0_0.gz")))[16 + 3]);
        Assertions.assertTrue(putWhole(store, 3));
        Assertions.assertArrayEquals(Files.readAllBytes(this.folder.resolve("3/0_0.gz")),
                store.read(FAR, store.stateOf(FAR).version(), version).packed(), "nobody knows what was different in between");
    }

    @Test
    void aFileThatCannotBeOpenedRightNowStays() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        putWhole(store, 1);
        PieceStore.State before = store.stateOf(FAR);
        Path file = this.folder.resolve("3/0_0.gz");
        Assumptions.assumeTrue(Files.getFileStore(file).supportsFileAttributeView("posix"));
        Files.setPosixFilePermissions(file, Set.of());
        Assumptions.assumeFalse(Files.isReadable(file), "somebody who may read everything");
        Assertions.assertThrows(IOException.class, () -> putWhole(store, 2));
        Assertions.assertEquals(before, store.stateOf(FAR));
        Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        Assertions.assertFalse(putWhole(store, 1));
        Assertions.assertTrue(putWhole(store, 2));
    }

    private static @NotNull List<Piece> props(int x, int content) {
        return List.of(new Piece(7, x, 0, ByteBuffer.wrap(new byte[] {1, 2, 3, (byte) content})));
    }

    private static byte[] packed(@NotNull PieceStore store, int x) throws IOException {
        MapFile file = store.read(new PieceStore.Key(7, x, 0), store.stateOf(new PieceStore.Key(7, x, 0)).version(), -1);
        return file == null ? null : Pack.unzip(file.packed());
    }

    @Test
    void allPropsLieInOneFile() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertTrue(Files.notExists(this.folder.resolve("props.log")), "nobody needs it without props");
        store.put(props(0, 4));
        store.put(props(2, 5));
        store.put(props(4, 6));
        store.put(props(2, 7));
        Assertions.assertTrue(Files.notExists(this.folder.resolve("7")));
        tidyAll(store);
        Assertions.assertFalse(new NoteFile(this.folder.resolve("props.log")).shorten(), "nothing of before is left in there");
        Assertions.assertTrue(store.remove(new PieceStore.Key(7, 2, 0), 1));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        for (PieceStore one : List.of(store, again)) {
            Assertions.assertArrayEquals(new byte[] {1, 2, 3, 4}, Arrays.copyOfRange(packed(one, 0), 16, 20));
            Assertions.assertEquals(7, packed(one, 1)[19]);
            Assertions.assertNull(packed(one, 2));
        }
        Assertions.assertEquals(store.filesOf(7), again.filesOf(7));
        Assertions.assertTrue(again.put(props(0, 4)).isEmpty());
        again.clear();
        Assertions.assertNull(packed(again, 0));
        Assertions.assertEquals(0, Files.size(this.folder.resolve("props.log")));
    }

    /** As they were up to version 0.1.5. */
    private void layPropsLoose(@NotNull PieceStore store, int x) throws IOException {
        Files.createDirectories(this.folder.resolve("7"));
        Files.write(this.folder.resolve("7/" + x + "_0.gz"), store.read(new PieceStore.Key(7, x, 0), -1, -1).packed());
    }

    @Test
    void propsOfOlderVersionsGoIntoTheOneFileAndKeepTheirVersions() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(props(0, 4));
        store.put(props(2, 5));
        store.save();
        List<PieceStore.State> before = store.filesOf(7);
        layPropsLoose(store, 0);
        layPropsLoose(store, 1);
        // Nothing in the list
        Files.write(this.folder.resolve("7/9_0.gz"), new byte[50]);
        Files.delete(this.folder.resolve("props.log"));
        store = new PieceStore(this.folder);
        Assertions.assertTrue(Files.notExists(this.folder.resolve("7")));
        Assertions.assertEquals(before, store.filesOf(7));
        Assertions.assertEquals(List.of(), store.lostProps());
        Assertions.assertEquals(4, packed(store, 0)[19]);
        Assertions.assertEquals(5, packed(store, 1)[19]);
        Assertions.assertNull(packed(store, 9));
        Assertions.assertNull(new NoteFile(this.folder.resolve("props.log")).note(new ChunkPlace(9, 0)));
        // A kill before the last of them went, and then something new
        layPropsLoose(store, 1);
        store.put(props(2, 6));
        Assertions.assertEquals(6, packed(new PieceStore(this.folder), 1)[19], "the older one does not come back");
    }

    @Test
    void whatIsMissingInTheFileOfPropsIsKnown() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(props(0, 4));
        store.put(props(2, 5));
        store.save();
        Path file = this.folder.resolve("props.log");
        byte[] all = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(all, all.length - 1));
        store = new PieceStore(this.folder);
        Assertions.assertEquals(List.of(new PieceStore.Key(7, 1, 0)), store.lostProps());
        int version = store.version();
        Assertions.assertEquals(1, store.put(props(2, 5)).size());
        Assertions.assertTrue(store.stateOf(new PieceStore.Key(7, 1, 0)).version() > version);
        Assertions.assertEquals(List.of(), store.lostProps());
    }

    @Test
    void theListOutlivesARestart() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertEquals(store.stateOf(NEAR).version(), again.stateOf(NEAR).version());
        Assertions.assertTrue(again.put(patch(0, 0, 1)).isEmpty());
    }

    @Test
    void theListIsWrittenAsPagesReadIt() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(-2, 6, 1));
        store.put(patch(2, -4, 1));
        int version = store.version();
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{\"0\":[[-4,8],[12,-20],[1,1],[" + (version - 3)
                + ",2]],\"2\":[[-1,2],[3,-5],[1,1],[" + (version - 2) + ",2]]}}", new String(Pack.unzip(store.list()), StandardCharsets.UTF_8));
        store.save();
        PieceStore again = new PieceStore(this.folder);
        for (int level : new int[] {0, 2}) {
            Assertions.assertEquals(2, store.filesOf(level).size());
            Assertions.assertEquals(store.filesOf(level), again.filesOf(level));
        }
    }

    private static @NotNull String text(byte @NotNull [] list) throws IOException {
        return new String(Pack.unzip(list), StandardCharsets.UTF_8);
    }

    @Test
    void pagesGetTheListOfALargeWorldInParts() throws IOException {
        PieceStore store = new PieceStore(this.folder, 6, 20);
        store.put(patch(0, 0, 1));
        store.put(patch(-1, 31, 1));
        store.put(List.of(new Piece(3, 0, 0, ByteBuffer.wrap(new byte[] {1}))));
        Assertions.assertArrayEquals(store.list(), store.listForPages(), "all of a small one");
        store.put(patch(-32, -1, 1));
        int version = store.version();
        Assertions.assertEquals("{\"version\":" + version + ",\"parts\":8192,\"files\":{\"3\":[[0],[0],[1],[" + (version - 2) + "]]}}", text(store.listForPages()));
        // A square has 64 files of level 0 along each side, and 16 of level 2
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{\"0\":[[0],[0],[1],[" + (version - 6) + "]],\"2\":[[0],[0],[1],[" + (version - 5) + "]]}}", text(store.partOfList(0, 0)));
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{\"0\":[[-2],[62],[1],[" + (version - 4) + "]],\"2\":[[-1],[15],[8],[" + (version - 3) + "]]}}", text(store.partOfList(-1, 0)));
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{\"0\":[[-64],[-2],[1],[" + (version - 1) + "]],\"2\":[[-16],[-1],[4],[" + version + "]]}}", text(store.partOfList(-1, -1)));
        Assertions.assertEquals("{\"version\":" + version + ",\"files\":{}}", text(store.partOfList(5, 5)));
        store.save();
        Assertions.assertEquals(3, new PieceStore(this.folder).countOf(0), "the one on the disk has all");
    }

    @Test
    void aListFromBeforeItHadColumnsIsStillRead() throws IOException {
        Files.write(this.folder.resolve("list.gz"),
                Pack.zip("{\"0\":[-4,12,1,7,4,-8,9,3],\"version\":11}".getBytes(StandardCharsets.UTF_8)));
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(11, store.version());
        Assertions.assertEquals(List.of(new PieceStore.State(new PieceStore.Key(0, -4, 12), 1, 7),
                new PieceStore.State(new PieceStore.Key(0, 4, -8), 9, 3)), store.filesOf(0));
    }

    @Test
    void theOldestListsDoNotNameTheHighestVersion() throws IOException {
        Files.write(this.folder.resolve("list.gz"),
                Pack.zip("{\"0\":[-4,12,1,7],\"2\":[-1,3,1,5]}".getBytes(StandardCharsets.UTF_8)));
        PieceStore store = new PieceStore(this.folder);
        Assertions.assertEquals(7, store.version());
        store.put(patch(0, 0, 1));
        Assertions.assertTrue(store.stateOf(NEAR).version() > 7);
    }

    @Test
    void aMapThatWasDeletedAndDrawnAgainHasOtherVersions(@TempDir Path other) throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        PieceStore again = new PieceStore(other);
        again.put(patch(0, 0, 2));
        Assertions.assertNotEquals(store.stateOf(NEAR).version(), again.stateOf(NEAR).version());
    }

    @Test
    void aVersionIsNeverUsedAgainWhenItsFileIsGone() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(List.of(new Piece(0, 0, 0, null), new Piece(2, 0, 0, null)));
        store.save();
        int highest = store.version();
        PieceStore again = new PieceStore(this.folder);
        again.put(patch(0, 0, 3));
        Assertions.assertTrue(again.stateOf(NEAR).version() > highest);
        Assertions.assertTrue(again.stateOf(SHARED).version() > highest);
    }

    /** When the power fails, the last notes may not have come to the disk, but browsers keep what they were given. */
    @Test
    void aVersionThatNobodyNotedIsNotUsedAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(patch(0, 0, 2));
        Path notes = this.folder.resolve("list.log");
        byte[] all = Files.readAllBytes(notes);
        Files.write(notes, Arrays.copyOf(all, all.length / 2));
        PieceStore again = new PieceStore(this.folder);
        again.put(patch(0, 0, 3));
        Assertions.assertTrue(again.stateOf(NEAR).version() > store.version());
        Assertions.assertTrue(again.stateOf(SHARED).version() > store.version());
    }

    /** Nobody may have come to what is made of them before the next kill. */
    @Test
    void filesStayUnsureUntilTheListIsSaved() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        int version = store.version();
        for (int start = 0; start < 3; start++) {
            store = new PieceStore(this.folder);
            Assertions.assertEquals(Set.of(NEAR, SHARED), store.unsure());
            Assertions.assertTrue(store.version() > version);
        }
        store.save();
        Assertions.assertEquals(Set.of(), new PieceStore(this.folder).unsure());
    }

    @Test
    void filesArePackedAgainOnceNothingIsNewInThem() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        PieceStore.Key key = new PieceStore.Key(3, 0, 0);
        store.put(large(1));
        store.save();
        Path file = this.folder.resolve("3/0_0.gz");
        byte[] quick = Files.readAllBytes(file);
        int version = store.stateOf(key).version();
        Assertions.assertFalse(store.tidy(System.currentTimeMillis()), "too soon");
        // Those that nobody came to before the server stopped
        PieceStore again = new PieceStore(this.folder);
        while (again.tidy(System.currentTimeMillis())) {
            // A few milliseconds each time
        }
        byte[] small = Files.readAllBytes(file);
        Assertions.assertFalse(Packer.isPacked(quick, Packer.SQUEEZED));
        Assertions.assertTrue(isSqueezed(file));
        Assertions.assertTrue(small.length < quick.length);
        Assertions.assertArrayEquals(Pack.unzip(quick), Pack.unzip(small));
        Assertions.assertEquals(version, again.stateOf(key).version());
        Assertions.assertTrue(again.put(large(1)).isEmpty());
        Assertions.assertFalse(store.put(large(2)).isEmpty());
        Assertions.assertFalse(isSqueezed(file));
    }

    /** In a large world more files wait to be packed than there is memory for. */
    @Test
    void thoseThatAreNotInMemoryArePackedToo() throws IOException {
        PieceStore store = new PieceStore(this.folder, 100, 3);
        for (int x = 0; x < 8; x++) {
            store.put(List.of(new Piece(3, x * 2, 0, large(x).getFirst().content())));
        }
        // One of those that wait changes again, and one goes
        store.put(List.of(new Piece(3, 10, 0, large(20).getFirst().content())));
        store.remove(new PieceStore.Key(3, 6, 0), 1);
        store.save();
        for (int i = 0; i < 20; i++) {
            store.tidy(Long.MAX_VALUE);
        }
        store.save();
        Assertions.assertTrue(Files.size(this.folder.resolve("loose.txt")) > 0);
        PieceStore again = new PieceStore(this.folder, 100, 2);
        tidyAll(again);
        for (int x = 0; x < 8; x++) {
            Path file = this.folder.resolve("3/" + x + "_0.gz");
            Assertions.assertEquals(x != 6, Files.exists(file));
            Assertions.assertTrue(x == 6 || isSqueezed(file), file + " was forgotten");
        }
        Assertions.assertEquals(large(20).getFirst().content(), again.parts(new PieceStore.Key(3, 5, 0)).getFirst());
        again.save();
        Assertions.assertFalse(new PieceStore(this.folder).tidy(System.currentTimeMillis()), "nothing is left");
    }

    /** The server was killed after that, so the next start hears of it from the journal. */
    @Test
    void aFileThatWaitedAndWentCountsNoMore() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        for (int x = 0; x < 8; x++) {
            store.put(List.of(new Piece(3, x * 2, 0, large(x).getFirst().content())));
        }
        store.save();
        for (int x = 0; x < 8; x++) {
            store.remove(new PieceStore.Key(3, x, 0), 1);
        }
        PieceStore again = new PieceStore(this.folder, 100, 2);
        Assertions.assertEquals(0, again.countOf(3));
        Assertions.assertEquals(0, again.countWaiting());
    }

    @Test
    void whatChangesWhileItIsPackedStaysAsItIsNow() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(large(1));
        PieceStore.Key key = new PieceStore.Key(3, 0, 0);
        Path file = this.folder.resolve("3/0_0.gz");
        for (int steps = 1; steps < 6; steps++) {
            for (int i = 0; i < steps; i++) {
                Assertions.assertTrue(store.tidy(Long.MAX_VALUE));
            }
            Assertions.assertFalse(isSqueezed(file), "not done yet");
            Assertions.assertEquals(List.of(key), store.put(large(steps + 1)));
            tidyAll(store);
            Assertions.assertTrue(isSqueezed(file));
            Assertions.assertEquals(large(steps + 1).getFirst().content(), store.parts(key).getFirst());
            store.put(large(1));
        }
    }

    @Test
    void realBlocksAreGuessedWhenThatSavesABlockOfTheDisk() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        PieceStore.Key key = new PieceStore.Key(0, 0, 0);
        ByteBuffer land = GuesserTest.land(new Random(5), 40, 8, 4);
        store.put(key, parts(land));
        store.save();
        Path file = this.folder.resolve("0/0_0.gz");
        long quick = Files.size(file);
        int version = store.stateOf(key).version();
        tidyAll(store);
        Assertions.assertTrue(Guesser.isGuessed(Files.readAllBytes(file)));
        Assertions.assertTrue(Files.size(file) < quick);
        Assertions.assertEquals(version, store.stateOf(key).version());
        // It is still known what is in it, also after a restart, and it can change like any other
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertFalse(again.put(key, parts(land)));
        Assertions.assertEquals(Arrays.asList(parts(land)), again.parts(key));
        tidyAll(again);
        ByteBuffer[] little = parts(land);
        little[1] = ByteBuffer.allocate(little[1].limit() + 1).put(little[1]).rewind();
        Assertions.assertTrue(again.put(key, little));
        Assertions.assertFalse(Guesser.isGuessed(Files.readAllBytes(file)));
        MapFile steps = again.read(key, again.stateOf(key).version(), version);
        Assertions.assertNotNull(steps);
        Assertions.assertEquals("LM-STEPS", new String(Pack.unzip(steps.packed()), 0, 8, StandardCharsets.US_ASCII));
        ByteBuffer[] changed = parts(GuesserTest.land(new Random(6), 40, 20, 4));
        Assertions.assertTrue(again.put(key, changed));
        // This one is so much smaller that nobody looks for the best gzip
        tidyAll(again);
        Assertions.assertTrue(Guesser.isGuessed(Files.readAllBytes(file)));
        Assertions.assertEquals(Arrays.asList(changed), again.parts(key));
        ByteBuffer[] calm = parts(GuesserTest.land(new Random(7), 40, 30, 12));
        Assertions.assertTrue(again.put(key, calm));
        tidyAll(again);
        Assertions.assertTrue(Packer.isPacked(Files.readAllBytes(file), Packer.SMALLEST), "both take two blocks, and gzip is quicker");
        Assertions.assertEquals(Arrays.asList(calm), again.parts(key));
    }

    @Test
    void filesOfAnOlderPackingAreGuessedToo() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        PieceStore.Key key = new PieceStore.Key(0, 0, 0);
        ByteBuffer land = GuesserTest.land(new Random(5), 40, 8, 4);
        store.put(key, parts(land));
        store.save();
        Path file = this.folder.resolve("0/0_0.gz");
        Squeezer squeezer = new Squeezer();
        ByteBuffer dense = new Dense().shrink(land);
        squeezer.start(dense.array(), dense.limit());
        while (squeezer.goOn()) {
            // Until it is done
        }
        Files.write(file, squeezer.finish());
        Files.writeString(this.folder.resolve("loose.txt"), "packing 3\n");
        PieceStore again = new PieceStore(this.folder);
        tidyAll(again);
        Assertions.assertTrue(Guesser.isGuessed(Files.readAllBytes(file)));
        Assertions.assertEquals(Arrays.asList(parts(land)), again.parts(key));
    }

    private static @NotNull ByteBuffer @NotNull [] parts(@NotNull ByteBuffer file) {
        ByteBuffer[] parts = new ByteBuffer[4];
        for (int i = 0, from = 16; i < 4; i++) {
            parts[i] = ByteBuffer.wrap(Arrays.copyOfRange(file.array(), from, from += file.getInt(i * 4)));
        }
        return parts;
    }

    /** Of very few bytes the usual gzip sometimes makes one or two less. */
    @Test
    void noFileGetsLarger() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        Path file = this.folder.resolve("0/0_0.gz");
        long was = Files.size(file);
        tidyAll(store);
        Assertions.assertTrue(Files.size(file) <= was, Files.size(file) + " instead of " + was);
    }

    @Test
    void whatGoesWhileItIsPackedDoesNotComeBack() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        PieceStore.Key key = new PieceStore.Key(3, 0, 0);
        Path file = this.folder.resolve("3/0_0.gz");
        store.put(large(1));
        store.tidy(Long.MAX_VALUE);
        store.remove(key, 1);
        tidyAll(store);
        Assertions.assertTrue(Files.notExists(file));
        store.put(large(1));
        store.tidy(Long.MAX_VALUE);
        store.discard(key);
        tidyAll(store);
        Assertions.assertTrue(Files.notExists(file));
        store.put(large(1));
        store.tidy(Long.MAX_VALUE);
        store.clear();
        tidyAll(store);
        Assertions.assertTrue(Files.notExists(file));
    }

    @Test
    void readingAnotherFileMeanwhileChangesNothing() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(large(1));
        store.put(patch(0, 0, 1));
        store.tidy(Long.MAX_VALUE);
        while (!isSqueezed(this.folder.resolve("3/0_0.gz"))) {
            store.put(patch(0, 0, 2));
            store.put(patch(0, 0, 1));
            store.tidy(Long.MAX_VALUE);
        }
        Assertions.assertEquals(large(1).getFirst().content(), store.parts(new PieceStore.Key(3, 0, 0)).getFirst());
    }

    @Test
    void picturesFromFarAwayStayQuickToRead() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        ByteBuffer content = large(1).getFirst().content();
        store.put(List.of(new Piece(8, 0, 0, content), new Piece(9, 0, 0, content)));
        tidyAll(store);
        Assertions.assertTrue(isSqueezed(this.folder.resolve("8/0_0.gz")));
        Assertions.assertTrue(Packer.isPacked(Files.readAllBytes(this.folder.resolve("9/0_0.gz")), Packer.SMALL));
    }

    @Test
    void piecesAreDenseOnlyWhereNobodyNotices() throws IOException {
        Random random = new Random(6);
        ByteBuffer before = ByteBuffer.wrap(DenseTest.piece(random, 50, 9));
        ByteBuffer after = ByteBuffer.wrap(before.array().clone());
        after.put(after.limit() - 5, (byte) (before.get(after.limit() - 5) + 1));
        PieceStore store = new PieceStore(this.folder);
        store.put(List.of(new Piece(0, 0, 0, before), new Piece(0, 1, 0, after)));
        // Somebody has it
        store.read(NEAR, -1, -1);
        Path file = this.folder.resolve("0/0_0.gz");
        byte[] plain = Pack.unzip(Files.readAllBytes(file));
        int version = store.stateOf(NEAR).version();
        tidyAll(store);
        Assertions.assertTrue(Pack.unzip(Files.readAllBytes(file)).length < plain.length / 2);
        Assertions.assertTrue(store.put(List.of(new Piece(0, 0, 0, before))).isEmpty(), "the same piece");
        store.put(List.of(new Piece(0, 0, 0, after)));
        MapFile steps = store.read(NEAR, store.stateOf(NEAR).version(), version);
        byte[] now = Pack.unzip(Files.readAllBytes(file));
        Assertions.assertTrue(steps.packed().length < 200, "only what is different");
        // The page makes its older version plain before it takes these
        Assertions.assertArrayEquals(now, StepsReader.apply(plain, steps.packed()));
    }

    @Test
    void stepsBeginWithWhatSomebodyMayHave() throws IOException {
        byte[] dots = new byte[4000];
        new Random(8).nextBytes(dots);
        PieceStore store = new PieceStore(this.folder);
        List<Integer> versions = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            dots[i] = 1;
            dots[i + 9] ^= 1;
            store.put(List.of(new Piece(3, 0, 0, ByteBuffer.wrap(dots.clone()))));
            PieceStore.Key key = store.filesOf(3).getFirst().key();
            versions.add(store.stateOf(key).version());
            if (i == 2) {
                store.read(key, versions.getLast(), -1);
            }
        }
        PieceStore.Key key = store.filesOf(3).getFirst().key();
        // Nobody can have the second, and the fourth is on the way from the third to the fifth
        Assertions.assertTrue(store.read(key, versions.get(4), versions.get(1)).packed().length > 3000);
        Assertions.assertTrue(store.read(key, versions.get(4), versions.get(2)).packed().length < 200);
        store.save();
        PieceStore again = new PieceStore(this.folder);
        dots[20] ^= 1;
        again.put(List.of(new Piece(3, 0, 0, ByteBuffer.wrap(dots))));
        Assertions.assertTrue(again.read(key, again.stateOf(key).version(), versions.get(4)).packed().length < 200, "browsers keep what they had before a start");
    }

    @Test
    void anOlderMapIsPackedAgain() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(large(1));
        store.save();
        Path loose = this.folder.resolve("loose.txt");
        // As older versions left it: nothing was packed in a hurry
        Files.writeString(loose, "packing 2\n");
        PieceStore again = new PieceStore(this.folder);
        Assertions.assertTrue(again.tidy(System.currentTimeMillis()));
        Assertions.assertTrue(again.tidy(System.currentTimeMillis()));
        again.save();
        Assertions.assertEquals("packing 4\n3/0_0\n", Files.readString(loose), "the server may stop before it is done");
        PieceStore third = new PieceStore(this.folder);
        while (third.tidy(System.currentTimeMillis())) {
            // A few milliseconds each time
        }
        Assertions.assertTrue(isSqueezed(this.folder.resolve("3/0_0.gz")));
        third.save();
        Assertions.assertEquals("packing 4\n", Files.readString(loose));
    }

    @Test
    void landThatIsGoneLosesItsFile() throws IOException {
        PieceStore store = new PieceStore(this.folder);
        store.put(patch(0, 0, 1));
        store.put(List.of(new Piece(0, 0, 0, null)));
        Assertions.assertEquals(0, store.stateOf(NEAR).pieces());
        Assertions.assertTrue(Files.notExists(this.folder.resolve("0/0_0.gz")));
    }
}
