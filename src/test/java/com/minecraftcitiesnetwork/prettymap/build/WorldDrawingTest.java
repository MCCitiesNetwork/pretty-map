package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What stays of a world's map when something goes wrong on the way, or its owner wants another one. */
class WorldDrawingTest {

    private static final Logger LOG = Logger.getLogger("test");
    private static final long LATER = 1L << 42;
    private static final long STEP = 1_000_000;
    private static final DrawingRules WITH = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD, BlockDetail.Kind.BANNER, BlockDetail.Kind.SIGN));
    private static final DrawingRules WITHOUT = new DrawingRules(50, 5, 400, 0, true, Set.of(BlockDetail.Kind.HEAD, BlockDetail.Kind.BANNER));

    @TempDir
    private Path folder;
    private final ReadThreads threads = new ReadThreads();
    private final Memory memory = new Memory();
    private HeadSkins skins;
    private BlockShapes shapes;
    private PatchBuilder builder;

    private static final class Memory implements LiveChunks {

        private final Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        private final Set<ChunkPlace> built = new HashSet<>();

        private void build(@NotNull ChunkPlace chunk, @NotNull List<ChunkSection> sections) {
            this.chunks.put(chunk, sections);
            this.built.add(chunk);
        }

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
    }

    @BeforeEach
    void open() throws IOException {
        Path pack = this.folder.resolve("pack/assets/minecraft");
        Files.createDirectories(pack.resolve("blockstates"));
        Files.createDirectories(pack.resolve("models"));
        Files.createDirectories(pack.resolve("textures/block"));
        for (String block : new String[] {"stone", "dirt", "oak_sign"}) {
            Files.writeString(pack.resolve("blockstates/" + block + ".json"), "{\"variants\":{\"\":{\"model\":\"" + (block.equals("oak_sign") ? "none" : "cube") + "\"}}}");
        }
        Files.writeString(pack.resolve("models/none.json"), "{}");
        Files.writeString(pack.resolve("models/cube.json"), ("{'textures':{'a':'block/full'},'elements':[{'from':[0,0,0],'to':[16,16,16],'faces':{"
                + "'up':{'texture':'#a'},'down':{'texture':'#a'},'north':{'texture':'#a'},'south':{'texture':'#a'},'west':{'texture':'#a'},'east':{'texture':'#a'}}}]}").replace('\'', '"'));
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "png", pack.resolve("textures/block/full.png").toFile());
        Packs packs = new Packs(List.of(this.folder.resolve("pack")), name -> Map.of(), Map.of(), LOG);
        this.shapes = packs.shapes(packs.open(), List.of());
        this.builder = new PatchBuilder(this.shapes);
        this.skins = new HeadSkins(this.folder, () -> SkinWebsites.NONE, numbers -> { }, LOG);
    }

    @AfterEach
    void close() {
        this.skins.close();
        this.threads.close();
    }

    private static List<ChunkSection> chunk(@NotNull String thing, int at) {
        long[] data = new long[256];
        Arrays.fill(data, 0, 16, 0x1111111111111111L);
        data[(256 + at) / 16] |= 2L << at % 16 * 4;
        return List.of(new ChunkSection(4, new String[] {"minecraft:air", "minecraft:stone", thing}, data));
    }

    private void save(List<BlockDetail> details) throws IOException {
        Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        for (int i = 0; i < 1024; i++) {
            chunks.put(new ChunkPlace(i % 32, i / 32), chunk("minecraft:oak_sign[rotation=0]", 0));
        }
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 100, chunks, Map.of(new ChunkPlace(2, 3), details));
    }

    private WorldDrawing map(@NotNull MapArea area, @NotNull DrawingRules rules, @NotNull LiveChunks live) throws IOException {
        WorldDrawing map = new WorldDrawing(new MapWorld("test", this.folder.resolve("region"), area, WorldKind.LAND), this.folder.resolve("map"), live, () -> true,
                new PropFiles(this.folder), this.skins, new BannerFiles(this.folder), new MapPictures(this.folder, null, LOG), this.threads, () -> false, LOG);
        map.follow(rules, 0);
        map.showLooks(this.shapes);
        return map;
    }

    private boolean draw(@NotNull WorldDrawing map, @NotNull WorldDrawing.Task task) {
        return map.draw(task, this.builder, () -> DrawnLooks.of(this.shapes, 0), false);
    }

    /** Two regions that say the same. */
    private WorldDrawing largeMapWithASign() throws IOException {
        save(List.of(new BlockDetail(32, 65, 48, BlockDetail.SIGN + "red\nhello\n")));
        Files.copy(this.folder.resolve("region/r.0.0.mca"), this.folder.resolve("region/r.1.0.mca"));
        WorldDrawing map = map(new MapArea(128, 128, 700, 63), WITH, LiveChunks.NONE);
        while (map.lookForDetails(LATER)) {
            // Until all is read
        }
        return map;
    }

    private Set<ChunkPlace> noted() throws IOException {
        return DetailNotes.ofBlocks(this.folder.resolve("map")).read(LOG).keySet();
    }

    @Test
    void aSmallerMapThatShowsLessKeepsWhatIsDrawn() throws IOException {
        largeMapWithASign().close(LATER);
        ChunkPlace beside = new ChunkPlace(1, 0);
        Assertions.assertTrue(noted().contains(beside));
        MapArea small = new MapArea(128, 128, 60, 63);
        WorldDrawing map = map(small, WITHOUT, LiveChunks.NONE);
        Assertions.assertFalse(noted().contains(beside), "nobody would look at land outside the map again");
        Assertions.assertTrue(draw(map, map.next(LATER)));
        map.save(LATER + 1);
        Assertions.assertNull(map(small, WITHOUT, LiveChunks.NONE).next(LATER * 2), "it does not have to be drawn again");
        Assertions.assertEquals(List.of(), DetailNotes.ofBlocks(this.folder.resolve("map")).read(LOG).values().stream().flatMap(note -> note.details().stream()).toList());
    }

    @Test
    void whatIsDrawnIsSavedEvenIfTheNotesCannotBe() throws IOException {
        save(List.of(new BlockDetail(32, 65, 48, BlockDetail.SIGN + "red\nhello\n")));
        MapArea area = new MapArea(128, 128, 60, 63);
        WorldDrawing map = map(area, WITH, LiveChunks.NONE);
        Path notes = this.folder.resolve("map/details.log");
        // Nothing can be written there
        Files.createDirectories(notes.resolve("inside"));
        Assertions.assertTrue(draw(map, map.next(LATER)));
        map.save(LATER + 1);
        Files.delete(notes.resolve("inside"));
        Files.delete(notes);
        WorldDrawing again = map(area, WITHOUT, LiveChunks.NONE);
        Assertions.assertEquals(1, again.store().filesOf(1).size());
        ChunkLedger ledger = new ChunkLedger(this.folder.resolve("map/chunks.gz"));
        Assertions.assertTrue(ledger.load());
        Assertions.assertEquals(1, ledger.drawn().size());
    }

    @Test
    void nothingStaysUndrawnAfterADrawingThatFailed() throws IOException {
        save(List.of());
        WorldDrawing map = map(new MapArea(256, 128, 140, 63), WITHOUT, this.memory);
        long now = LATER;
        for (WorldDrawing.Task task = map.next(now); task != null; task = map.next(now)) {
            Assertions.assertTrue(draw(map, task));
        }
        // In the middle of the patch 0, 0, so nobody else looks at them
        ChunkPlace one = new ChunkPlace(8, 8);
        ChunkPlace other = new ChunkPlace(9, 8);
        this.memory.build(one, chunk("minecraft:dirt", 5));
        map.notice(System.currentTimeMillis());
        now += STEP;
        Assertions.assertTrue(draw(map, map.next(now)));
        // Both change, and the map hears of the second while it draws the first
        this.memory.build(one, chunk("minecraft:dirt", 7));
        map.notice(System.currentTimeMillis());
        this.memory.chunks.put(other, chunk("minecraft:dirt", 9));
        now += STEP;
        Assertions.assertFalse(map.draw(map.next(now), this.builder, () -> {
            throw new IllegalStateException("something is wrong with a pack");
        }, false));
        now += STEP;
        Assertions.assertTrue(draw(map, map.next(now)), "something in it is another one by now, so it is tried again");
        now += STEP;
        Assertions.assertNull(map.next(now));
        map.showOnly((x, z) -> x < 400 || z < 64 || z >= 192);
        Assertions.assertNotNull(map.next(now + STEP), "a patch with other land is drawn again");
    }

    @Test
    void aPackMayGoWhileTheMapRuns() throws IOException {
        save(List.of());
        Path pack = this.folder.resolve("pack");
        Path zip = this.folder.resolve("pack.zip");
        try (FileSystem inside = FileSystems.newFileSystem(zip, Map.of("create", "true")); Stream<Path> all = Files.walk(pack)) {
            for (Path file : all.filter(Files::isRegularFile).toList()) {
                Path to = inside.getPath(pack.relativize(file).toString());
                Files.createDirectories(to.getParent());
                Files.copy(file, to);
            }
        }
        Packs packs = new Packs(List.of(zip), name -> Map.of(), Map.of(), LOG);
        try (Assets assets = packs.open()) {
            this.shapes = packs.shapes(assets, List.of());
            this.builder = new PatchBuilder(this.shapes);
            WorldDrawing map = map(new MapArea(128, 128, 60, 63), WITHOUT, LiveChunks.NONE);
            assets.relax();
            Files.move(zip, this.folder.resolve("away.zip"));
            Assertions.assertTrue(draw(map, map.next(LATER)));
        }
    }

    /** In a large world there is no time for all regions at once, so each look goes on where the last one ended. */
    @Test
    void eachRegionHasItsTurnWhenThereIsTimeForOnlyOne() throws IOException {
        save(List.of());
        Path far = this.folder.resolve("region/r.1.0.mca");
        Files.copy(this.folder.resolve("region/r.0.0.mca"), far);
        WorldDrawing map = map(new MapArea(128, 128, 700, 63), WITHOUT, LiveChunks.NONE);
        int looks = 1;
        while (map.look(LATER, 0)) {
            looks++;
        }
        Assertions.assertTrue(looks > 4, "the area has many regions: " + looks);
        for (WorldDrawing.Task task = map.next(LATER); task != null; task = map.next(LATER)) {
            Assertions.assertTrue(draw(map, task));
        }
        Files.delete(this.folder.resolve("region/r.0.0.mca"));
        Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        for (int i = 0; i < 1024; i++) {
            chunks.put(new ChunkPlace(32 + i % 32, i / 32), chunk("minecraft:dirt", 3));
        }
        TestWorld.writeWithDetails(this.folder.resolve("region"), chunk -> 200, chunks, Map.of());
        Files.setLastModifiedTime(far, FileTime.fromMillis(Files.getLastModifiedTime(far).toMillis() + 5_000));
        Assertions.assertNull(map.next(LATER * 2));
        for (int i = 0; i < looks; i++) {
            map.look(LATER, 0);
        }
        WorldDrawing.Task built = map.next(LATER * 2);
        Assertions.assertNotNull(built, "what changed in the last region is found");
        Assertions.assertTrue(draw(map, built));
    }

    @Test
    void aSaveThatTookLongPutsTheNextOffButNotForGood() {
        Assertions.assertEquals(60_000, WorldDrawing.pauseAfter(0));
        Assertions.assertEquals(60_000, WorldDrawing.pauseAfter(900));
        Assertions.assertEquals(150_000, WorldDrawing.pauseAfter(3_000), "a large world writes for 2 percent of the time at most");
        Assertions.assertEquals(600_000, WorldDrawing.pauseAfter(60_000), "the disk hung");
    }
}
