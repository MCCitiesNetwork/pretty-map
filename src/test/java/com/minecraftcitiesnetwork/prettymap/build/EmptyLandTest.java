package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Patches with nothing in them are not drawn. All files still have to be the same as if they were, so each test has a place that looks empty but is not. */
class EmptyLandTest {

    private static final Logger LOG = Logger.getLogger("test");
    private static final long LATER = 1L << 42;
    private static final WorldDrawing.Shapes NO_NAMES = () -> new DrawnLooks(0, 0, 0);
    /**
     * Reaches over the regions on all sides. The land lies between its middle and the empty patches west and north of it, so it is drawn before
     * those have their turn. Whatever is drawn after them has them drawn again.
     */
    private static final MapArea AREA = new MapArea(600, 600, 900, 900, 63);

    @TempDir
    private Path folder;
    /** In the north-western corner of its region, so nothing at all lies west and north of it. */
    private RandomWorld world = new RandomWorld(new Random(3), new ChunkPlace(0, 0), new ChunkPlace(7, 7));
    private final PatchBuilder builder = new PatchBuilder(new RandomWorld.KnownLooks());
    private final ReadThreads threads = new ReadThreads();
    private HeadSkins skins;
    private int drawn;
    private long clock = LATER;

    /** The server has all of the world in memory. */
    private class InMemory implements LiveChunks {

        private boolean isNamed;

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            // Each chunk only once, as the server does
            Collection<ChunkPlace> all = this.isNamed ? List.of() : List.copyOf(EmptyLandTest.this.world.all());
            this.isNamed = true;
            return all;
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return holds(chunk) ? EmptyLandTest.this.world.at(chunk.x(), chunk.z()) : null;
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return EmptyLandTest.this.world.all().contains(chunk);
        }
    }

    /** It says so of places without a chunk as well, so no patch counts as empty. */
    private final class Everything extends InMemory {

        @Override
        public @NotNull List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            return EmptyLandTest.this.world.at(chunk.x(), chunk.z());
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return true;
        }
    }

    @BeforeEach
    void open() throws IOException {
        this.skins = new HeadSkins(this.folder, () -> SkinWebsites.NONE, numbers -> { }, LOG);
    }

    @AfterEach
    void close() {
        this.skins.close();
        this.threads.close();
    }

    private void saveWorld() throws IOException {
        save(100, this.world.all());
    }

    private void save(int time, @NotNull Collection<ChunkPlace> chunks) throws IOException {
        TestWorld.write(this.folder.resolve("region"), time, chunks, chunk -> this.world.at(chunk.x(), chunk.z()));
    }

    private @NotNull WorldDrawing draw(@NotNull String name, @NotNull LiveChunks live, @NotNull Props props) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), AREA, WorldKind.LAND), this.folder.resolve(name), live, () -> true, new PropFiles(this.folder),
                this.skins, new BannerFiles(this.folder), new MapPictures(this.folder, null, LOG), this.threads, () -> false, LOG);
        map.showLooks(new RandomWorld.KnownLooks());
        map.showProps(props);
        drawNow(map);
        return map;
    }

    private void drawNow(@NotNull WorldDrawing map) throws IOException {
        map.look(0);
        map.notice(0);
        this.drawn = 0;
        for (WorldDrawing.Task task = map.next(LATER); task != null || map.isPassing(); task = map.next(LATER)) {
            if (task != null) {
                Assertions.assertTrue(map.draw(task, this.builder, NO_NAMES, false));
                this.drawn++;
            }
        }
        // What lies far away is written only some time after the last time
        map.show(this.clock += 100_000, change -> { });
    }

    /** All files of a map, with what they hold. */
    private static @NotNull List<String> files(@NotNull WorldDrawing map) throws IOException {
        List<String> files = new ArrayList<>();
        for (int level = 0; level <= 11; level++) {
            for (PieceStore.State file : map.store().filesOf(level)) {
                byte[] content = Pack.unzip(map.store().read(file.key(), file.version(), -1).packed());
                files.add(file.key() + " " + file.pieces() + ", " + content.length + " bytes, sum " + Arrays.hashCode(content));
            }
        }
        return files;
    }

    /** Returns the files of the map, which are those of one where no patch was passed. */
    private @NotNull List<String> compare(@NotNull WorldDrawing map, @NotNull Props props) throws IOException {
        int some = this.drawn;
        List<String> files = files(map);
        WorldDrawing all = draw("all", new Everything(), props);
        Assertions.assertTrue(some < this.drawn, "patches are passed, or this shows nothing: " + some + " of " + this.drawn);
        Assertions.assertEquals(files(all), files);
        return files;
    }

    /** Each piece also holds the blocks just beside it, so there is a file even where only the neighbour has land. */
    @Test
    void besideARegionLiesTheEdgeOfItsLand() throws IOException {
        saveWorld();
        List<String> files = compare(draw("map", LiveChunks.NONE, Props.NONE), Props.NONE);
        PieceStore.Key beside = new PieceStore.Key(0, -1, 0);
        Assertions.assertTrue(files.stream().anyMatch(file -> file.startsWith(beside + " ")), "or this shows nothing");
    }

    /** The server names it before anything is drawn there, and then never again. */
    @Test
    void landThatTheServerHasNotSavedYetIsThere() throws IOException {
        Assertions.assertFalse(compare(draw("map", new InMemory(), Props.NONE), Props.NONE).isEmpty());
    }

    /** The server was killed before it saved new land that was on the map already. Nothing but the files of the map tell of that land. */
    @Test
    void landThatTheServerLostGoesFromTheMap() throws IOException {
        Assertions.assertFalse(files(draw("map", new InMemory(), Props.NONE)).isEmpty());
        Assertions.assertEquals(List.of(), files(draw("map", LiveChunks.NONE, Props.NONE)));
    }

    /** All in that file counts as lost, also the patches that nobody has ever drawn. Meanwhile somebody builds, and comes to one of those. */
    @Test
    void landBesideEmptyPatchesComesBackAfterItsFileFromAfarBroke() throws IOException {
        this.world = new RandomWorld(new Random(3), new ChunkPlace(0, 0), new ChunkPlace(51, 7));
        save(100, this.world.all().stream().filter(chunk -> chunk.x() < 8 || chunk.x() >= 32).toList());
        WorldDrawing map = draw("map", LiveChunks.NONE, Props.NONE);
        map.save(0);
        map.relax();
        Files.write(this.folder.resolve("map/3/0_0.gz"), new byte[] {1, 2, 3});
        this.world.fill(20, 100, 20, 30, 130, 30, 7);
        // All land between the two comes. That in the east does not notice, and has to come back as well
        save(101, this.world.all().stream().filter(chunk -> chunk.x() < 32).toList());
        Path region = this.folder.resolve("region/r.0.0.mca");
        Files.setLastModifiedTime(region, FileTime.fromMillis(Files.getLastModifiedTime(region).toMillis() + 5_000));
        drawNow(map);
        compare(map, Props.NONE);
    }

    @Test
    void whatStandsWhereThereIsNoLandIsThere() throws IOException {
        saveWorld();
        // Far enough away to share no file with the land
        Props chair = new OneChair(new ChunkPlace(70, 70));
        List<String> files = compare(draw("map", LiveChunks.NONE, chair), chair);
        Assertions.assertEquals(1, files.stream().filter(file -> file.contains("level=" + PropWriter.LEVEL)).count());
    }
}
