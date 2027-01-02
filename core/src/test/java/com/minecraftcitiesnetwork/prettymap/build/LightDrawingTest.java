package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.LitSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.LampLight;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.store.LightFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LightDrawingTest {

    private static final ChunkPlace NEAR = new ChunkPlace(-1, -1);
    private static final ChunkPlace FAR = new ChunkPlace(-32, -32);

    @TempDir
    private Path folder;
    private long now;
    private int touches;
    private @Nullable Land land;

    private final class Part implements LightDrawing.Shown {

        @Override
        public int cut(int patchX, int patchZ) {
            return new LandCut(LightDrawingTest.this.land).number(patchX, patchZ);
        }

        @Override
        public boolean holds(int blockX, int blockZ) {
            return LightDrawingTest.this.land == null || LightDrawingTest.this.land.holds(blockX, blockZ);
        }
    }

    /** A floor of stone, with this light everywhere above it. */
    private void save(int savedAt, int light) throws IOException {
        save(savedAt, light, List.of(NEAR, FAR));
    }

    private void save(int savedAt, int light, @NotNull List<ChunkPlace> chunks) throws IOException {
        byte[] all = new byte[2048];
        Arrays.fill(all, (byte) (light * 17));
        TestWorld.writeLit(this.folder.resolve("region"), savedAt, chunks, chunk -> List.of(
                new LitSection(new ChunkSection(3, new String[] {"minecraft:stone"}, null), null),
                new LitSection(new ChunkSection(4, new String[] {"minecraft:air"}, null), all)));
        // Tests are quicker than the clocks of some disks
        Files.setLastModifiedTime(this.folder.resolve("region/r.-1.-1.mca"), FileTime.fromMillis(1_000_000 + 1000L * this.touches++));
    }

    private static @NotNull List<ChunkLedger.Place> patches() {
        List<ChunkLedger.Place> patches = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            patches.add(new ChunkLedger.Place(-1 - i % 4, -1 - i / 4));
        }
        return patches;
    }

    private void draw(@NotNull LightDrawing light, @NotNull Predicate<ChunkLedger.Place> isDrawn) {
        // The list of files is not written after each of them
        this.now += 100_000;
        light.finish(new ChunkLedger.Place(-1, -1), isDrawn, this.now);
    }

    /** What whoever draws one of the two chunks finds in it. Empty when nobody has to look there. */
    private @NotNull Map<ChunkPlace, LightDrawing.Found> whileDrawing(@NotNull LightDrawing light, @NotNull ChunkPlace chunk) throws IOException {
        int[] savedAt = new RegionFolder(this.folder.resolve("region")).savedAt(-1, -1);
        Assertions.assertNotNull(savedAt);
        int at = savedAt[(chunk.z() & 31) * 32 + (chunk.x() & 31)];
        Looks looks = light.looksFor(chunk, at);
        try (RegionFolder regions = new RegionFolder(this.folder.resolve("region"))) {
            RegionFolder.Detailed<LightDrawing.Found> all = regions.detailedChunk(chunk.x(), chunk.z(), Set.of(), LightDrawing.Found.with(looks == null ? null : new LampLight(looks), at));
            Assertions.assertNotNull(all);
            return all.light() == null ? Map.of() : Map.of(chunk, all.light());
        }
    }

    private @NotNull LightDrawing open() throws IOException {
        LightDrawing light = new LightDrawing(this.folder.resolve("region"), this.folder, patches(), new Part(), Logger.getLogger("test"));
        light.showLooks(new RandomWorld.KnownLooks());
        return light;
    }

    /** Returns how often it had something to do. */
    private int finish(@NotNull LightDrawing light) {
        this.now += 100_000;
        int turns = 0;
        while (light.goOn(this.now)) {
            turns++;
            Assertions.assertTrue(turns < 1000);
        }
        return turns;
    }

    private int light(@NotNull ChunkPlace chunk, int cellX, int cellZ) throws IOException {
        return new LightFiles(this.folder).cells(-1, -1)[((chunk.z() & 31) * 8 + cellZ) * 256 + (chunk.x() & 31) * 8 + cellX] & 15;
    }

    @Test
    void lampsShineWhereTheyWereSaved() throws IOException {
        save(1, 9);
        finish(open());
        Assertions.assertEquals(9, light(NEAR, 7, 7));
        Assertions.assertEquals(9, light(FAR, 0, 0));
        Assertions.assertEquals(0, light(new ChunkPlace(-5, -5), 0, 0));
    }

    @Test
    void onlyWhatWasSavedAgainIsReadAgain() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        Assertions.assertTrue(finish(light) > 0);
        Assertions.assertEquals(0, finish(light));
        save(2, 4);
        finish(light);
        Assertions.assertEquals(4, light(NEAR, 0, 0));
        // The same time of saving: nothing says that there is anything new
        save(2, 12);
        finish(open());
        Assertions.assertEquals(4, light(NEAR, 0, 0));
    }

    @Test
    void whatWasFoundWhileDrawingIsNotReadAgain() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        for (ChunkPlace chunk : List.of(NEAR, FAR)) {
            light.take(whileDrawing(light, chunk));
        }
        // Only now, with the last patch of the region, so the files never hold half of it for long
        draw(light, patch -> patch.x() == -1);
        Assertions.assertEquals(0, light(NEAR, 0, 0));
        draw(light, patch -> true);
        Assertions.assertEquals(9, light(NEAR, 0, 0));
        Assertions.assertEquals(9, light(FAR, 7, 7));
        Assertions.assertEquals(Map.of(), whileDrawing(light, NEAR));
        // Other light, and nothing says so: whoever reads it again shows that
        save(1, 4);
        finish(light);
        finish(open());
        Assertions.assertEquals(9, light(NEAR, 0, 0));
    }

    @Test
    void whatWasSavedWhileDrawingIsReadAgain() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        light.take(whileDrawing(light, NEAR));
        save(2, 4);
        light.take(whileDrawing(light, FAR));
        draw(light, patch -> true);
        Assertions.assertEquals(0, light(NEAR, 0, 0));
        Assertions.assertEquals(4, light(FAR, 0, 0));
        finish(light);
        Assertions.assertEquals(4, light(NEAR, 0, 0));
    }

    @Test
    void lampsOfAPatchThatIsNeverDrawnAreFoundAllTheSame() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        light.take(whileDrawing(light, NEAR));
        draw(light, patch -> patch.x() == -1);
        finish(light);
        Assertions.assertEquals(9, light(NEAR, 0, 0));
        Assertions.assertEquals(9, light(FAR, 0, 0));
    }

    @Test
    void whoeverDrawsLeavesLandAloneOfWhichOnlyAPartIsOnTheMap() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        Map<ChunkPlace, LightDrawing.Found> found = whileDrawing(light, NEAR);
        this.land = (x, z) -> x < -8;
        light.lookAgain();
        Assertions.assertEquals(Map.of(), whileDrawing(light, NEAR));
        light.take(found);
        draw(light, patch -> true);
        finish(light);
        Assertions.assertEquals(9, light(NEAR, 3, 0));
        Assertions.assertEquals(0, light(NEAR, 4, 0));
    }

    @Test
    void hiddenLandDoesNotShine() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        this.land = (x, z) -> x < -300;
        light.lookAgain();
        finish(light);
        Assertions.assertEquals(0, light(NEAR, 0, 0));
        Assertions.assertEquals(9, light(FAR, 0, 0));
        // Within a chunk as well
        this.land = (x, z) -> x < -8;
        light.lookAgain();
        finish(light);
        Assertions.assertEquals(9, light(NEAR, 3, 0));
        Assertions.assertEquals(0, light(NEAR, 4, 0));
    }

    @Test
    void lampsOutsideTheMapGo() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        light.trim();
        Assertions.assertEquals(9, light(NEAR, 7, 7));
        new LightDrawing(this.folder.resolve("region"), this.folder, List.of(new ChunkLedger.Place(5, 5)), new Part(),
                Logger.getLogger("test")).trim();
        Assertions.assertEquals(0, light(NEAR, 7, 7));
        Assertions.assertTrue(new LightFiles(this.folder).places().isEmpty());
        try (Stream<Path> files = Files.walk(this.folder.resolve("light"))) {
            Assertions.assertEquals(List.of("list.gz", "saved.log"), files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).sorted().toList());
        }
        // Back on the map
        finish(open());
        Assertions.assertEquals(9, light(NEAR, 7, 7));
    }

    @Test
    void damagedFilesAreMadeAnew() throws IOException {
        save(1, 9);
        finish(open());
        for (String name : List.of("0/-1_-1.gz", "3/-1_-1.gz", "list.gz")) {
            Path file = this.folder.resolve("light").resolve(name);
            if (Files.exists(file)) {
                Files.write(file, new byte[0]);
            }
            // The same light as before, so the new file is the same as the damaged one was
            save(2 + this.touches, 9);
            finish(open());
            Assertions.assertEquals(9, light(NEAR, 0, 0), name);
            Assertions.assertEquals(9, light(FAR, 0, 0), name);
        }
    }

    /** Nobody hears of the chunks that the server has in memory until there is nothing to draw. */
    @Test
    void lampsShineOnWhileAllIsDrawnAgain() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        light.redraw();
        light.take(whileDrawing(light, NEAR));
        draw(light, patch -> true);
        Assertions.assertEquals(9, light(NEAR, 0, 0));
        Assertions.assertEquals(9, light(FAR, 7, 7));
        // And after a kill at just this moment
        finish(open());
        Assertions.assertEquals(9, light(FAR, 7, 7));
    }

    @Test
    void lampsThatAreGoneOrHiddenDoNotShineOnWhileAllIsDrawnAgain() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        save(2, 9, List.of(NEAR));
        light.redraw();
        light.take(whileDrawing(light, NEAR));
        draw(light, patch -> true);
        Assertions.assertEquals(0, light(FAR, 7, 7));
        save(3, 9);
        finish(light);
        Assertions.assertEquals(9, light(NEAR, 0, 0));
        // Far enough from the other chunk that all of the land around that one is on the map
        this.land = (x, z) -> x < -200;
        light.redraw();
        Map<ChunkPlace, LightDrawing.Found> found = whileDrawing(light, FAR);
        Assertions.assertEquals(Set.of(FAR), found.keySet());
        light.take(found);
        draw(light, patch -> true);
        Assertions.assertEquals(0, light(NEAR, 0, 0));
        Assertions.assertEquals(9, light(FAR, 7, 7));
    }

    /** As with a full disk. */
    @Test
    void lampsThatCouldNotBeWrittenAreFoundAgain() throws IOException {
        save(1, 9);
        Path inTheWay = Files.createDirectories(this.folder.resolve("light/0/-1_-1.gz.new"));
        LightDrawing light = open();
        finish(light);
        Files.delete(inTheWay);
        finish(light);
        finish(open());
        Assertions.assertEquals(9, light(NEAR, 0, 0));
    }

    /** What shines on was not read, so a chunk that somebody takes out of the world has to count as another one than that. */
    @Test
    void lampsThatShineOnGoOutWithTheirChunk() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        light.redraw();
        light.take(whileDrawing(light, NEAR));
        draw(light, patch -> true);
        Assertions.assertEquals(9, light(FAR, 7, 7));
        // The server stops before all is drawn, and the owner takes land out of the world
        light.close();
        save(2, 9, List.of(NEAR));
        finish(open());
        Assertions.assertEquals(9, light(NEAR, 0, 0));
        Assertions.assertEquals(0, light(FAR, 7, 7));
    }

    @Test
    void aNewLookOfThingsFindsLampsAnew() throws IOException {
        save(1, 9);
        LightDrawing light = open();
        finish(light);
        save(1, 4);
        light.redraw();
        finish(light);
        Assertions.assertEquals(4, light(NEAR, 0, 0));
    }
}
