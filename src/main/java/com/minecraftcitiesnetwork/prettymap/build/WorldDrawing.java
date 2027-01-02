package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.PatchView;
import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import com.minecraftcitiesnetwork.prettymap.city.Prop;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.store.DetailNotes;
import com.minecraftcitiesnetwork.prettymap.store.FarPictures;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.HeadBook;
import com.minecraftcitiesnetwork.prettymap.store.HeightNews;
import com.minecraftcitiesnetwork.prettymap.store.Journal;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The map of one world: where something was built, which patches have to be drawn, and how to draw one. Only the thread
 * of {@link MapWorker} may use it.
 */
final class WorldDrawing {

    private static final int CHUNKS = Patch.SIZE / 16;
    /** So many pieces of props lie next to each other in a patch. */
    private static final int PIECES = Patch.SIZE / Piece.CELLS;
    private static final int MARGIN = PatchBuilder.MARGIN / 16;
    /** What says which chunks are drawn is written as a whole. After a kill, new land since then is drawn again. */
    private static final long SAVE_LAND_EVERY = 60_000;
    /** Changes are in the journals as well. */
    private static final long SAVE_EVERY = 300_000;
    /** Of a large world these files have hundreds of megabytes. Then it waits so many times longer than it took to write them the last time. */
    private static final int SAVE_PAUSE = 50;
    /** But no longer than this: a disk that did not answer for a minute says nothing of the next time, and after a kill all land since the last time is drawn again. */
    private static final long LONGEST_PAUSE = 600_000;
    /** With nothing to draw it may write at most so many bytes for each millisecond since the last time, or a large world where people build all day wears out the disk. */
    private static final int SAVED_AT_MOST = 200;
    /** So long it may ask the disk which regions were saved, and the same while it goes through them for the first time. Then it goes on the next time. */
    private static final long LOOK_AT_ONCE = TimeUnit.MILLISECONDS.toNanos(20);
    private static final long FIRST_LOOK_AT_ONCE = TimeUnit.MILLISECONDS.toNanos(200);
    /** So long it goes through patches with nothing in them before it draws the next one. */
    private static final long PASS_AT_ONCE = TimeUnit.MILLISECONDS.toNanos(20);
    /** Files of these levels hold all that a patch puts on the disk, or are made of that and no wider than a few patches: blocks and cells, the land from afar, props and the finest pictures. */
    private static final int[] NEAR_LEVELS = {0, 1, 2, 3, 7, Picture.FIRST};
    /** How often to ask the server what is different in its memory. */
    static final long NOTICE_EVERY = 200;
    /** The same while no page is open. The server keeps no chunk that is gone for longer than three times this. */
    private static final long NOTICE_AT_LEISURE = 5_000;
    /** Somebody may be watching a place that changed, so it is shown at once, but not more often than this. */
    private static final long SHOW_CHANGE_EVERY = 200;
    /** From far away a change is so small that it can wait for others. */
    private static final long SHOW_GROUND_EVERY = 3_000;
    private static final long SHOW_LAND_EVERY = 10_000;
    private static final int TRIES = 3;
    /** So many files of land outside the map go in one turn. */
    private static final int TRIM = 16;
    private static final long TRY_AGAIN = 1_000;

    /**
     * A patch to draw. The one with the lowest rank comes first.
     *
     * @param isChange whether it was drawn before, and only something in it is different
     */
    record Task(@NotNull WorldDrawing world, @NotNull ChunkLedger.Place place, double rank, boolean isChange) {
    }

    private final MapWorld world;
    private final MapArea area;
    private final LiveChunks live;
    private final BooleanSupplier isWatched;
    private final RegionFolder regions;
    private final ReadAhead readAhead;
    private final SharedChunks shared = new SharedChunks();
    private final WholeRegions whole = new WholeRegions();
    private final Path folder;
    private final PieceStore store;
    /** Only under an open sky does it get dark. */
    private final @Nullable LightDrawing light;
    private final GroundMap ground;
    private final FarPictures pictures = new FarPictures();
    private final ChunkLedger ledger;
    /** The chunks that were drawn since the ledger was written, maybe with blocks that the server has not saved yet. */
    private final Journal ahead;
    private final Set<ChunkPlace> noted = new HashSet<>();
    private final BooleanSupplier isStopped;
    private final Logger logger;

    /** What the server said is different, and nobody has looked at yet. */
    private final Set<ChunkPlace> noticed = new LinkedHashSet<>();
    private final Map<ChunkPlace, Long> lastTouched = new HashMap<>();
    private final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
    private DrawingRules rules = DrawingRules.USUAL;
    private final Waiting waiting = new Waiting();
    private final Restless restless = new Restless();
    private final Views views = new Views();
    private final Map<ChunkLedger.Place, Integer> failed = new HashMap<>();
    /** Patches that other threads build now, with the chunks as they were when those began. */
    private final Map<ChunkLedger.Place, Flight> flights = new HashMap<>();
    /** Cannot be drawn. Left alone until something in them changes. */
    private final Set<ChunkLedger.Place> broken = new HashSet<>();
    private final Set<PieceStore.Key> unsent = new HashSet<>();
    /** Heights that pages have not heard of yet. */
    private HeightNews unsentTops = new HeightNews();
    /** All that are on the map. */
    private final List<ChunkLedger.Place> patches;
    /** Those that still have to be drawn, in their order. Large maps have so many that nobody should go through all of them in each turn. */
    private final Deque<ChunkLedger.Place> open = new ArrayDeque<>();
    /** The regions with land of the map, neighbours together, as they come from the same part of the ledger. */
    private final List<ChunkPlace> regionsInOrder;
    /** What is left of land that was on the map when it was larger or had another middle. Null until somebody has looked. */
    private Deque<PieceStore.State> outside;
    private LandCut cut = LandCut.NONE;
    private final PropFiles models;
    private Props props = Props.NONE;
    /** Whether nobody has looked yet what is different in all of them. */
    private boolean arePropsNew = true;
    private PropWriter propWriter;
    private final WorldDetails details;
    /** What hangs or stands there without being a block, and is not from another plugin. */
    private final WorldDetails entities;
    private final EntityDetails entityFiles;
    private final BannerFiles banners;
    private final MapPictures maps;
    /** Whether pages have to hear that blocks or props look different, even if nothing else changed. */
    private boolean areLooksUnsent;
    private int left;
    private boolean hasCounted;
    private boolean isPassing;
    private long lastSave = System.currentTimeMillis();
    private long saveTook;
    /** The region to look at next, and how many nobody has looked at since the start. */
    private int nextRegion;
    private int unseenRegions;
    private long lastShown;
    private long lastNotice;
    private long lastGround;
    private boolean isChangeUnsent;
    private boolean isUnsaved;
    private int missed;

    /**
     * @param isWatched whether any page is open that shows this world
     * @param isStopped whether to leave everything as it is now, and only write it down
     */
    WorldDrawing(@NotNull MapWorld world, @NotNull Path folder, @NotNull LiveChunks live,
                 @NotNull BooleanSupplier isWatched, @NotNull PropFiles models, @NotNull HeadSkins skins, @NotNull BannerFiles banners, @NotNull MapPictures maps, @NotNull ReadThreads threads,
                 @NotNull BooleanSupplier isStopped, @NotNull Logger logger) throws IOException {
        this.world = world;
        this.area = world.area();
        this.live = live;
        this.isWatched = isWatched;
        this.models = models;
        this.regions = new RegionFolder(world.regions());
        this.folder = folder;
        this.store = new PieceStore(folder);
        this.ledger = new ChunkLedger(folder.resolve("chunks.gz"));
        this.ahead = new Journal(folder.resolve("chunks.log"), 2);
        this.isStopped = isStopped;
        this.logger = logger;
        this.patches = patches();
        this.regionsInOrder = this.patches.stream().map(patch -> new ChunkPlace(patch.x() * CHUNKS >> 5, patch.z() * CHUNKS >> 5)).distinct()
                .sorted(Comparator.<ChunkPlace>comparingInt(region -> region.z() >> 1).thenComparingInt(region -> region.x() >> 1)).toList();
        this.unseenRegions = this.regionsInOrder.size();
        this.details = new WorldDetails(world.regions(), new RegionFolder(world.regions()), DetailNotes.ofBlocks(folder), this.patches, skins, maps, logger);
        this.readAhead = new ReadAhead(world.regions(), threads, this.whole);
        this.entityFiles = new EntityDetails(world.regions(), live::paintings);
        this.entities = new WorldDetails(world.regions(), this.entityFiles, DetailNotes.ofEntities(folder), this.patches, skins, maps, logger);
        this.banners = banners;
        this.maps = maps;
        this.light = world.kind() != WorldKind.LAND ? null : new LightDrawing(world.regions(), folder, this.patches, new LightDrawing.Shown() {

            @Override
            public int cut(int patchX, int patchZ) {
                return WorldDrawing.this.ledger.cut(new ChunkLedger.Place(patchX, patchZ));
            }

            @Override
            public boolean holds(int blockX, int blockZ) {
                return WorldDrawing.this.cut.land() == null || WorldDrawing.this.cut.land().holds(blockX, blockZ);
            }
        }, logger);
        if (!this.ledger.load()) {
            this.store.clear();
        }
        if (this.ledger.drawn().removeIf(patch -> !this.area.holds(patch.x(), patch.z()))) {
            // Before any of its files go: if the map is larger again after a kill, all of that has to be drawn
            this.ledger.save(Set.of());
        }
        String sight = DrawnArea.sightOf(folder);
        boolean isOther = sight != null && !sight.equals(world.sight().toString());
        this.ground = new GroundMap(this.store, this.area.west(), this.area.north(), this.area.steps());
        // From older versions, which did not find the land again in a map of another size, and wrote down all heights
        Files.deleteIfExists(folder.resolve("ground.gz"));
        Files.deleteIfExists(folder.resolve("tops.gz"));
        // After a kill the finest pictures may be new, and those made of them not. Drawn again, the finest come out the same
        this.pictures.note(this.store.unsure());
        // A ledger of an older version takes much memory until it is written anew
        this.isUnsaved = !this.store.unsure().isEmpty() || this.ledger.isOld();
        drawLostLand();
        startAfterKill();
        if (isOther) {
            redraw();
            // Before it says so below, or a kill in between would leave some of it as it was
            this.ledger.save(Set.of());
        }
        DrawnArea.write(folder, world);
    }

    private void drawLostLand() throws IOException {
        Set<ChunkLedger.Place> withoutProps = new HashSet<>();
        for (PieceStore.Key file : this.store.lostProps()) {
            withoutProps.add(new ChunkLedger.Place(Math.floorDiv(file.x() * 2 * Piece.CELLS, Patch.SIZE), Math.floorDiv(file.z() * 2 * Piece.CELLS, Patch.SIZE)));
        }
        List<ChunkLedger.Place> lost = this.ledger.drawn().stream()
                .filter(patch -> withoutProps.contains(patch) || this.ground.isLost(patch.x(), patch.z())).toList();
        if (!lost.isEmpty()) {
            this.logger.warning("A file of the map of " + this.world.id() + " was broken or missing. Drawing " + lost.size() + " places again.");
            // The files of that land are written before the ledger is, so after a kill in between only this tells of it
            note(lost.stream().map(patch -> new ChunkPlace(patch.x() * CHUNKS + CHUNKS / 2, patch.z() * CHUNKS + CHUNKS / 2)).collect(Collectors.toSet()));
            for (ChunkLedger.Place patch : lost) {
                this.ledger.drawn().remove(patch);
                // Or the next change there would only draw itself, and the patch would count as drawn
                this.views.take(patch);
                touchAfar(patch);
            }
            this.isUnsaved = true;
        }
        this.ground.forgetLost();
    }

    /** What was drawn after the last save may show blocks that the server has lost, so it is drawn again. */
    private void startAfterKill() throws IOException {
        List<int[]> notes = this.ahead.read();
        for (int[] chunk : notes) {
            Set<ChunkLedger.Place> around = patchesAround(chunk[0], chunk[1]);
            this.ledger.drawn().removeAll(around);
            around.stream().filter(patch -> this.area.holds(patch.x(), patch.z()))
                    .forEach(this::touchAfar);
        }
        if (!notes.isEmpty()) {
            this.ledger.save(Set.of());
            this.ahead.clear();
        }
    }

    /** Whatever shows this patch from afar is drawn again. */
    private void touchAfar(@NotNull ChunkLedger.Place patch) {
        this.ground.touch(patch.x(), patch.z());
        this.pictures.touch(patch.x(), patch.z());
    }

    private boolean isChangedAfar() {
        return this.ground.isChanged() || this.pictures.isChanged();
    }

    @NotNull String id() {
        return this.world.id();
    }

    @NotNull PieceStore store() {
        return this.store;
    }

    @NotNull GroundMap ground() {
        return this.ground;
    }

    /** Draws everything anew, while the old map stays on show. */
    void redraw() {
        this.flights.clear();
        this.failed.clear();
        this.broken.clear();
        this.views.clear();
        this.ledger.drawn().clear();
        this.isUnsaved = true;
        if (this.light != null) {
            this.light.redraw();
        }
    }

    /**
     * Draws only this land from now on, and patches again where that makes a difference.
     *
     * @param land null for all there is
     */
    void showOnly(@Nullable Land land) {
        this.cut = new LandCut(land);
        boolean isOther = false;
        for (ChunkLedger.Place patch : this.patches) {
            int number = this.cut.number(patch.x(), patch.z());
            if (number != this.ledger.cut(patch)) {
                this.ledger.setCut(patch, number);
                this.ledger.drawn().remove(patch);
                this.flights.remove(patch);
                this.failed.remove(patch);
                this.broken.remove(patch);
                this.views.take(patch);
                // After a kill there may be files from afar that its heights know nothing of
                touchAfar(patch);
                isOther = true;
            }
        }
        if (isOther) {
            if (this.light != null) {
                this.light.lookAgain();
            }
            // At once, so that no patch counts as drawn that has another edge by now
            this.isUnsaved = true;
            save(System.currentTimeMillis());
        }
    }

    /** Shows what stands in the world without being a block. Until it is ready, nothing is drawn. */
    void showProps(@NotNull Props props) {
        this.props = props;
        this.arePropsNew = true;
        // They would be written with things that are not ready
        this.flights.clear();
    }

    /** Finds out where something else stands than when the patches were drawn, while the map was off or since. */
    private void compareProps() {
        this.arePropsNew = false;
        // From now on only news count
        this.props.changed();
        Set<ChunkLedger.Place> chunks = new HashSet<>(this.ledger.withProps());
        this.props.chunks().forEach(chunk -> chunks.add(new ChunkLedger.Place(chunk.x(), chunk.z())));
        if (!this.rules.details().isEmpty()) {
            this.details.chunks().forEach(chunk -> chunks.add(new ChunkLedger.Place(chunk.x(), chunk.z())));
            this.entities.chunks().forEach(chunk -> chunks.add(new ChunkLedger.Place(chunk.x(), chunk.z())));
        }
        boolean isOther = false;
        // One region after the other, as details are unpacked by region
        for (ChunkLedger.Place chunk : chunks.stream().sorted(Comparator.<ChunkLedger.Place>comparingInt(chunk -> chunk.z() >> 5).thenComparingInt(chunk -> chunk.x() >> 5)).toList()) {
            if (this.ledger.noteProps(chunk, numberOf(new ChunkPlace(chunk.x(), chunk.z())))) {
                ChunkLedger.Place patch = patchOf(chunk.x(), chunk.z());
                this.ledger.drawn().remove(patch);
                this.failed.remove(patch);
                this.broken.remove(patch);
                this.views.take(patch);
                isOther = true;
            }
        }
        if (isOther) {
            // At once, so that no patch counts as drawn that shows something else
            this.isUnsaved = true;
            save(System.currentTimeMillis());
        }
    }

    /** Stays the same as long as the same things stand at the same places and look the same, in whatever order they are named. */
    private int numberOf(@NotNull ChunkPlace chunk) {
        List<Object> all = new ArrayList<>(this.props.in(chunk));
        all.addAll(this.details.in(chunk, this.rules.details()));
        for (BlockDetail one : this.entities.in(chunk, this.rules.details())) {
            // Another one once something else is painted on a map
            all.add(one.kind() == BlockDetail.Kind.MAP ? Map.entry(one, this.maps.pictureOf(HangingLooks.mapIn(one))) : one);
        }
        int number = 0;
        for (Object one : all) {
            int own = one.hashCode() * 0x9e3779b9;
            number += own ^ own >>> 15;
        }
        return all.isEmpty() ? 0 : number == 0 ? 1 : number;
    }

    private void noticeProps(long now) {
        if (this.arePropsNew || !this.props.isReady()) {
            return;
        }
        Set<ChunkPlace> changed = new LinkedHashSet<>(this.props.changed());
        if (!this.rules.details().isEmpty()) {
            this.details.hear(this.live.details(), now);
            changed.addAll(this.details.changed(now));
            // First the frames and then the maps: whatever is in the frames that came is among those maps
            Map<ChunkPlace, List<LiveChunks.Entity>> hanging = this.live.entities();
            if (this.rules.hasMaps()) {
                this.maps.hear(this.live.maps());
            }
            Map<ChunkPlace, List<BlockDetail>> told = new HashMap<>();
            hanging.forEach((chunk, all) -> told.put(chunk, this.entityFiles.calm(all)));
            this.entities.hear(told, now);
            changed.addAll(this.entities.changed(now));
        }
        for (ChunkPlace chunk : changed) {
            int number = numberOf(chunk);
            ChunkLedger.Place patch = patchOf(chunk.x(), chunk.z());
            if (this.ledger.noteProps(new ChunkLedger.Place(chunk.x(), chunk.z()), number)) {
                this.isUnsaved = true;
                this.broken.remove(patch);
                if (isShown(patch)) {
                    addWaiting(patch, chunk, now, 0);
                }
            }
        }
    }

    private @NotNull List<Piece> drawProps(@NotNull ChunkLedger.Place place, @NotNull PatchView view) {
        List<Prop> all = new ArrayList<>();
        List<PropWriter.Sign> signs = new ArrayList<>();
        List<List<BlockDetail>> texts = Stream.<List<BlockDetail>>generate(ArrayList::new).limit(PIECES * PIECES).toList();
        for (int i = 0; i < CHUNKS * CHUNKS && this.ledger.cut(place) != LandCut.NOTHING; i++) {
            ChunkPlace chunk = new ChunkPlace(place.x() * CHUNKS + i % CHUNKS, place.z() * CHUNKS + i / CHUNKS);
            for (BlockDetail detail : this.details.in(chunk, this.rules.details())) {
                if (detail.kind() == BlockDetail.Kind.SIGN) {
                    // Also those that nobody can see, as there is one number for all signs of a chunk
                    texts.get(i / CHUNKS * PIECES / CHUNKS * PIECES + i % CHUNKS * PIECES / CHUNKS).add(detail);
                    int stand = this.propWriter.signAt(view, detail.x(), detail.y(), detail.z());
                    if (stand >= 0) {
                        signs.add(new PropWriter.Sign(detail.x(), detail.y(), detail.z(), stand, SignTexts.glowOf(detail.look())));
                    }
                    continue;
                }
                Prop prop = propOf(detail, view);
                if (prop != null) {
                    all.add(prop);
                }
            }
            for (BlockDetail detail : this.entities.in(chunk, this.rules.details())) {
                Standing one = Standing.of(detail);
                if (detail.kind() == BlockDetail.Kind.TEXT) {
                    all.add(new Prop(Prop.text(DisplayTexts.numberIn(one)), one.x(), one.y(), one.z(), numbers(one.turn())));
                    continue;
                }
                all.add(detail.kind() == BlockDetail.Kind.MAP
                        ? Prop.map(this.maps.pictureOf(HangingLooks.mapIn(detail)), one.x(), one.y(), one.z(), numbers(one.turn()), one.model().endsWith(BlockDetail.GLOWS))
                        : prop(one.model(), one.x(), one.y(), one.z(), one.turn()));
            }
            for (Props.Placed prop : this.props.in(chunk)) {
                all.add(prop(prop.model(), prop.x(), prop.y(), prop.z(), prop.turn()));
            }
        }
        return this.propWriter.write(view, all, signs, texts.stream().mapToLong(SignTexts::sum).toArray());
    }

    private @NotNull Prop prop(@NotNull String model, double x, double y, double z, @NotNull List<Float> turn) {
        return new Prop(this.models.numberOf(model), x, y, z, numbers(turn));
    }

    private static float @NotNull [] numbers(@NotNull List<Float> turn) {
        float[] numbers = new float[Prop.TURN];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = turn.get(i);
        }
        return numbers;
    }

    /** Null when its block is another one now, or cannot be seen. */
    private @Nullable Prop propOf(@NotNull BlockDetail detail, @NotNull PatchView view) {
        Looks.Stand stand = this.propWriter.standAt(view, detail.x(), detail.y(), detail.z());
        if (stand == null || stand.kind() != detail.kind()) {
            return null;
        }
        boolean isHead = detail.kind() == BlockDetail.Kind.HEAD;
        Integer number = isHead ? HeadBook.numberOf(detail.look())
                : this.banners.numberOf(stand.colour(), detail.look().substring(BlockDetail.BANNER.length()));
        return number == null ? null : new Prop(isHead ? Prop.head(number) : Prop.banner(number), detail.x() + (double) stand.x(), detail.y() + (double) stand.y(),
                detail.z() + (double) stand.z(), stand.turn());
    }

    /** Blocks or props look different from now on. */
    void showLooks(@NotNull Looks looks) {
        this.areLooksUnsent = this.propWriter != null;
        this.propWriter = new PropWriter(looks);
        if (this.light != null) {
            this.light.showLooks(looks);
        }
    }

    /** Draws everything anew when blocks looked otherwise while it was drawn. Has to come before anything is drawn with these shapes. */
    void compareLooks(@NotNull BlockShapes shapes) {
        DrawnLooks drawn = this.ledger.looks();
        if (drawn == null || !drawn.areThoseOf(shapes)) {
            redraw();
            this.ledger.noteLooks(DrawnLooks.of(shapes, 0));
            // At once: the next start would not know that patches still have to be drawn
            save(System.currentTimeMillis());
        }
    }

    /** Whether blocks of the patch are on the map now, or on their way there. */
    private boolean isShown(@NotNull ChunkLedger.Place patch) {
        return this.flights.containsKey(patch)
                || this.ledger.drawn().contains(patch) && this.ledger.cut(patch) != LandCut.NOTHING;
    }

    /** Puts a patch on the list. One that is being built just now has to be finished first. */
    private void addWaiting(@NotNull ChunkLedger.Place patch, @NotNull ChunkPlace chunk, long now, long later) {
        Flight flight = this.flights.get(patch);
        if (flight == null) {
            this.waiting.add(patch, chunk, now, later);
        } else {
            flight.late().add(chunk);
        }
    }

    /** Patches that still have to be drawn, as of the last {@link #next}. */
    int left() {
        return this.left;
    }

    /** How far it is, as of the last {@link #next}. */
    @NotNull Progress.World progress() {
        return new Progress.World(this.world.id(), this.patches.size(), this.left, this.broken.size(), this.hasCounted);
    }

    /** False until {@link #left} says something, such as while it is not known yet what stands in the world without being a block. */
    boolean hasCounted() {
        return this.hasCounted;
    }

    /** What changed comes first, then what is nearest to the middle. Null when there is nothing to do yet. */
    @Nullable Task next(long now) {
        if (this.arePropsNew && this.props.isReady()) {
            compareProps();
        }
        if (this.arePropsNew) {
            return null;
        }
        findOpen();
        passEmpty();
        if (this.open.isEmpty()) {
            this.shared.clear();
        }
        this.left = this.open.size() + this.flights.size();
        this.hasCounted = true;
        ChunkLedger.Place built = this.waiting.first();
        if (built != null && this.waiting.dueAt(built) + leisure() <= now) {
            // Below zero, so that it comes before new land, and what waits for longest comes first
            return new Task(this, built, this.waiting.dueAt(built) - now - 1.0, true);
        }
        ChunkLedger.Place nearest = this.isPassing ? null : this.open.peek();
        return nearest == null ? null : new Task(this, nearest, rank(nearest), false);
    }

    /** They are drawn in their order, so whenever their number is another one than expected, some have to be drawn again. */
    private void findOpen() {
        while (!this.open.isEmpty() && !isOpen(this.open.peek())) {
            this.open.poll();
        }
        if (this.open.size() != countOpen()) {
            this.open.clear();
            this.patches.stream().filter(this::isOpen).sorted(Comparator.comparingDouble(this::rank)).forEach(this.open::add);
        }
    }

    /**
     * Patches with nothing in them count as drawn at once. Most of an area that reaches farther than anybody has been is like that, and drawing them as all others would keep several cores busy
     * for many minutes. Whatever is built or saved there later is found as everywhere else: the ledger knows that there was no chunk.
     */
    private void passEmpty() {
        long start = System.nanoTime();
        this.isPassing = false;
        for (ChunkLedger.Place next = this.open.peek(); next != null; next = this.open.peek()) {
            if (System.nanoTime() - start > PASS_AT_ONCE) {
                this.isPassing = true;
                return;
            }
            if (isOpen(next)) {
                if (!isEmpty(next)) {
                    return;
                }
                this.ledger.drawn().add(next);
                this.failed.remove(next);
                this.isUnsaved = true;
            }
            this.open.poll();
        }
    }

    /** Whether it has not come to the next patch to draw yet, as of the last {@link #next}, and should go on soon. */
    boolean isPassing() {
        return this.isPassing;
    }

    /** Whether neither the world nor the map has anything there. It looks at all chunks that {@link #chunksOf} names, as those beside a patch change how its edge looks. */
    private boolean isEmpty(@NotNull ChunkLedger.Place patch) {
        try {
            return !isOnDisk(patch) && (this.ledger.cut(patch) == LandCut.NOTHING || !hasChunks(patch)) && !hasProps(patch);
        } catch (IOException ex) {
            // Then it is drawn, which says what is wrong
            return false;
        }
    }

    private boolean isOnDisk(@NotNull ChunkLedger.Place patch) {
        for (int level : NEAR_LEVELS) {
            int wide = PieceStore.blocksOf(level);
            for (int z = Math.floorDiv(patch.z() * Patch.SIZE, wide); z * wide < (patch.z() + 1) * Patch.SIZE; z++) {
                for (int x = Math.floorDiv(patch.x() * Patch.SIZE, wide); x * wide < (patch.x() + 1) * Patch.SIZE; x++) {
                    if (this.store.stateOf(new PieceStore.Key(level, x, z)).pieces() != 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean hasChunks(@NotNull ChunkLedger.Place patch) throws IOException {
        for (int z = patch.z() * CHUNKS - MARGIN >> 5; z <= (patch.z() + 1) * CHUNKS + MARGIN - 1 >> 5; z++) {
            for (int x = patch.x() * CHUNKS - MARGIN >> 5; x <= (patch.x() + 1) * CHUNKS + MARGIN - 1 >> 5; x++) {
                if (this.regions.file(x, z).toFile().exists() || this.ledger.hasChunks(x, z)) {
                    return true;
                }
            }
        }
        return chunksOf(patch).stream().anyMatch(this.live::holds);
    }

    private boolean hasProps(@NotNull ChunkLedger.Place patch) {
        for (int i = 0; i < CHUNKS * CHUNKS; i++) {
            ChunkPlace chunk = new ChunkPlace(patch.x() * CHUNKS + i % CHUNKS, patch.z() * CHUNKS + i / CHUNKS);
            if (numberOf(chunk) != 0 || this.ledger.hasProps(new ChunkLedger.Place(chunk.x(), chunk.z()))) {
                return true;
            }
        }
        return false;
    }

    /** Without going through all patches. */
    private int countOpen() {
        Set<ChunkLedger.Place> others = new HashSet<>(this.broken);
        others.addAll(this.flights.keySet());
        others.removeAll(this.ledger.drawn());
        return this.patches.size() - this.ledger.drawn().size() - others.size();
    }

    private boolean isOpen(@NotNull ChunkLedger.Place patch) {
        return !this.ledger.drawn().contains(patch) && !this.broken.contains(patch) && !this.flights.containsKey(patch);
    }

    /** What is nearest to the middle comes first, and what failed before comes last. */
    private double rank(@NotNull ChunkLedger.Place patch) {
        return this.area.distance(patch.x(), patch.z()) + 1000 * this.failed.getOrDefault(patch, 0);
    }

    /** When the next change here may be drawn, in milliseconds. */
    long changeDue() {
        ChunkLedger.Place built = this.waiting.first();
        return built == null ? Long.MAX_VALUE : this.waiting.dueAt(built) + leisure();
    }

    /** What its displays say. Any thread may ask that. */
    @NotNull DisplayTexts texts() {
        return this.entities.texts();
    }

    /** The numbers of all maps in its frames. */
    @NotNull Set<Integer> mapsInFrames() {
        return this.entities.mapsInFrames();
    }

    /** What stands on its signs. Any thread may ask that. */
    @NotNull SignTexts signs() {
        return this.details.signs();
    }

    /** What the owner has set is another thing now. */
    void follow(@NotNull DrawingRules rules, long now) {
        if (!rules.details().equals(this.rules.details())) {
            this.arePropsNew = true;
            this.flights.clear();
        }
        this.live.seekDetails(rules.details());
        this.details.seek(kinds(rules, false)).forEach(this.live::askForDetails);
        this.entities.seek(kinds(rules, true)).forEach(this.live::askForEntities);
        this.rules = rules;
        this.readAhead.seek(sought());
        this.waiting.setRest(rules.rest(), now);
    }

    /** What whoever reads chunks of new land has to find in them besides their blocks. */
    private @NotNull Sought sought() {
        return new Sought(kinds(this.rules, false), this.details::withoutText, this.light == null || !this.rules.hasNight() ? Sought.NOTHING.lamps() : this.light::looksFor);
    }

    private static @NotNull Set<BlockDetail.Kind> kinds(@NotNull DrawingRules rules, boolean areEntities) {
        return rules.details().stream().filter(kind -> kind.isEntity() == areEntities).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * So long changes wait for others in the same place while no page is open, as most places are built at again and again.
     * Not part of when they are due, so that all are when somebody opens the map.
     */
    private long leisure() {
        return this.isWatched.getAsBoolean() ? 0 : this.rules.leisure();
    }

    /** Whether it is time for {@link #notice}. */
    boolean isNoticeDue(long now) {
        return now - this.lastNotice >= (this.isWatched.getAsBoolean() ? NOTICE_EVERY : NOTICE_AT_LEISURE);
    }

    /** When there is something to show the next time, in milliseconds. */
    long newsDue() {
        return this.isPassing ? 0 : Math.min(this.unsent.isEmpty() ? Long.MAX_VALUE : showDue(),
                isChangedAfar() ? this.lastGround + SHOW_GROUND_EVERY : Long.MAX_VALUE);
    }

    private @NotNull List<ChunkLedger.Place> patches() {
        List<ChunkLedger.Place> all = new ArrayList<>();
        int reach = this.area.reach() / Patch.SIZE + 1;
        int x = Math.floorDiv(this.area.middleX(), Patch.SIZE);
        int z = Math.floorDiv(this.area.middleZ(), Patch.SIZE);
        for (int i = z - reach; i <= z + reach; i++) {
            for (int k = x - reach; k <= x + reach; k++) {
                if (this.area.holds(k, i)) {
                    all.add(new ChunkLedger.Place(k, i));
                }
            }
        }
        return all;
    }

    /** Asks the server which chunks in its memory are different. */
    void notice(long now) {
        this.lastNotice = now;
        noticeProps(now);
        this.noticed.addAll(this.live.changed());
        // The server names each only once, so when one cannot be looked at, the others wait here for the next time
        while (!this.noticed.isEmpty()) {
            if (this.isStopped.getAsBoolean()) {
                // The next start finds them, as the server saves them after this
                return;
            }
            ChunkPlace chunk = this.noticed.iterator().next();
            this.noticed.remove(chunk);
            try {
                check(chunk, now);
            } catch (RuntimeException ex) {
                // Behind the others, so that they are not kept waiting for good
                this.noticed.add(chunk);
                throw ex;
            }
        }
        this.views.tidy(now);
    }

    /** Looks at a chunk again, and puts the patches around it on the list when its blocks are others. */
    private boolean check(@NotNull ChunkPlace chunk, long now) {
        if (patchesAround(chunk.x(), chunk.z()).stream().noneMatch(this::isShown)) {
            return false;
        }
        ChunkReader reader = new ChunkReader(this.regions, null, null, this.live, this.ledger, Sought.NOTHING);
        reader.read(chunk.x(), chunk.z());
        letGoOfFiles();
        if (reader.failure() != null) {
            this.logger.log(Level.FINE, "Will look at " + chunk + " again later", reader.failure());
        }
        reader.changed().forEach(changed -> wait(changed, null, now));
        askForDetails(reader);
        this.isUnsaved = true;
        return !reader.changed().isEmpty();
    }

    /** The kind of a block alone does not say whose head it is, or which patterns a banner has. */
    private void askForDetails(@NotNull ChunkReader reader) {
        if (!this.rules.details().isEmpty()) {
            reader.changed().stream().filter(chunk -> reader.mayHaveDetails(chunk, this.rules.details()) || this.details.holds(chunk))
                    .forEach(this.live::askForDetails);
        }
    }

    /** @param drawn a patch that is just being drawn with the new blocks, and need not wait for them */
    private void wait(@NotNull ChunkPlace chunk, @Nullable ChunkLedger.Place drawn, long now) {
        Set<ChunkLedger.Place> around = patchesAround(chunk.x(), chunk.z());
        this.broken.removeAll(around);
        around.removeIf(patch -> patch.equals(drawn) || !isShown(patch));
        if (!around.isEmpty()) {
            long later = this.restless.delay(chunk, fingerprintNow(chunk), now);
            around.forEach(patch -> addWaiting(patch, chunk, now, later));
        }
    }

    private int fingerprintNow(@NotNull ChunkPlace chunk) {
        try {
            return this.ledger.fingerprint(chunk.x(), chunk.z());
        } catch (IOException ex) {
            // Cannot be: it has just changed, so it is in memory. The change itself must not be lost over this
            this.logger.log(Level.FINE, "Could not look up chunk " + chunk, ex);
            return 0;
        }
    }

    /**
     * Finds the chunks that were saved again with other blocks: those that changed while the map was off, and whatever
     * nobody noticed. Of a large world it looks at a part each time.
     *
     * @return whether there are regions that nobody has looked at since the start, so that it should go on soon
     */
    boolean look(long now) {
        return look(now, this.unseenRegions > 0 ? FIRST_LOOK_AT_ONCE : LOOK_AT_ONCE);
    }

    /** @param most so many nanoseconds it may take. It looks at one region at least */
    boolean look(long now, long most) {
        long start = System.nanoTime();
        int all = this.regionsInOrder.size();
        for (int seen = 0; seen < all && (seen == 0 || System.nanoTime() - start < most); seen++) {
            if (this.isStopped.getAsBoolean()) {
                return false;
            }
            ChunkPlace region = this.regionsInOrder.get(this.nextRegion);
            this.nextRegion = (this.nextRegion + 1) % all;
            this.unseenRegions = Math.max(0, this.unseenRegions - 1);
            try {
                // 0 when there is no such file
                long touched = this.regions.file(region.x(), region.z()).toFile().lastModified();
                Long before = this.lastTouched.get(region);
                if (before != null && touched == before) {
                    continue;
                }
                int[] savedAt = this.regions.savedAt(region.x(), region.z());
                if (savedAt == null || look(region, savedAt, before == null, now)) {
                    this.lastTouched.put(region, touched);
                }
            } catch (IOException ex) {
                this.logger.log(Level.FINE, "Will look at region " + region + " again later", ex);
            } finally {
                letGoOfFiles();
            }
        }
        return this.unseenRegions > 0;
    }

    private boolean look(@NotNull ChunkPlace region, int @NotNull [] savedAt, boolean isFirst, long now) throws IOException {
        boolean isComplete = true;
        for (int i = 0; i < savedAt.length; i++) {
            int x = region.x() * 32 + i % 32;
            int z = region.z() * 32 + i / 32;
            int was = this.ledger.savedAt(x, z);
            if (savedAt[i] == was || patchesAround(x, z).stream().noneMatch(this::isShown)
                    // Drawn from memory after it was saved, so the file cannot say anything new
                    || !isFirst && was < 0 && savedAt[i] < -was) {
                continue;
            }
            if (this.isStopped.getAsBoolean()) {
                return false;
            }
            try {
                int fingerprint = ChunkReader.fingerprint(this.regions.chunk(x, z));
                this.isUnsaved = true;
                if (was != 0 && fingerprint == this.ledger.fingerprint(x, z)) {
                    this.ledger.look(x, z, savedAt[i], fingerprint);
                    continue;
                }
                if (!isFirst) {
                    // Built just before it was saved: the memory knows it as well, but was not asked since then
                    notice(now);
                }
                if (check(new ChunkPlace(x, z), now) && !isFirst) {
                    this.missed++;
                    this.logger.fine("Only the saved file showed what was built in chunk " + x + ", " + z);
                }
            } catch (IOException ex) {
                isComplete = false;
                this.logger.log(Level.FINE, "Will look at chunk " + x + ", " + z + " again later", ex);
            }
        }
        return isComplete;
    }

    /** How often a change was only found after the server had saved it. */
    int missed() {
        return this.missed;
    }

    private static @NotNull ChunkLedger.Place patchOf(int chunkX, int chunkZ) {
        return new ChunkLedger.Place(Math.floorDiv(chunkX, CHUNKS), Math.floorDiv(chunkZ, CHUNKS));
    }

    /** All patches that look at the chunk while they are drawn. */
    private static @NotNull Set<ChunkLedger.Place> patchesAround(int chunkX, int chunkZ) {
        Set<ChunkLedger.Place> around = new HashSet<>();
        for (int z = -MARGIN; z <= MARGIN; z += MARGIN) {
            for (int x = -MARGIN; x <= MARGIN; x += MARGIN) {
                around.add(patchOf(chunkX + x, chunkZ + z));
            }
        }
        return around;
    }

    /**
     * Returns whether the patch is drawn now. When the map is stopped, it is not, and nothing of it is written.
     *
     * @param isReadAhead whether other threads may read chunks meanwhile. Changes are so small that they never do
     */
    boolean draw(@NotNull Task task, @NotNull PatchBuilder builder, @NotNull Shapes shapes, boolean isReadAhead) {
        ChunkLedger.Place place = task.place;
        long start = System.currentTimeMillis();
        long worked = this.clock.getCurrentThreadCpuTime();
        Set<ChunkPlace> built = this.waiting.take(place);
        boolean isDrawn = false;
        try {
            ReadAhead ahead = isReadAhead && !task.isChange && startReading(place, 1) ? this.readAhead : null;
            isDrawn = drawPatch(place, built, task.isChange, ahead, builder, shapes);
        } catch (CancellationException ex) {
            built.forEach(chunk -> this.waiting.add(place, chunk, start, 0));
            return false;
        } catch (RuntimeException ex) {
            leaveOut(place, ex);
            return false;
        } finally {
            letGoOfFiles();
        }
        if (!task.isChange) {
            this.shared.tidy(chunksOf(place), chunk -> patchesAround(chunk.x(), chunk.z()).stream().anyMatch(this::isOpen));
        }
        long now = System.currentTimeMillis();
        // Not the time that has passed: while the server saves, a drawing mostly waits for the disk
        this.waiting.rest(place, now, (this.clock.getCurrentThreadCpuTime() - worked) / 1_000_000);
        if (!isDrawn && task.isChange) {
            built.forEach(chunk -> this.waiting.add(place, chunk, now, TRY_AGAIN));
        }
        return isDrawn;
    }

    /** Nobody should wait for the map when they move or delete a world. */
    private void letGoOfFiles() {
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
    }

    private void leaveOut(@NotNull ChunkLedger.Place place, @NotNull RuntimeException ex) {
        this.broken.add(place);
        this.ledger.drawn().remove(place);
        this.logger.log(Level.SEVERE, "Could not draw " + this.world.id() + " at block " + place.x() * Patch.SIZE
                + ", " + place.z() * Patch.SIZE + ", so the map leaves that place out.", ex);
    }

    /**
     * Whether a patch of new land may be handed to another thread. One without any land on the map takes no time, and
     * what was drawn before is best drawn at once.
     */
    boolean canTakeOff(@NotNull Task task) {
        return !task.isChange && this.ledger.cut(task.place) != LandCut.NOTHING;
    }

    /**
     * Reads the chunks of a patch of new land, so that another thread can build it. {@link #land} has to follow.
     *
     * @param more so many patches after this one are read ahead
     * @return null when it has to wait, as something could not be read or the map is stopped
     */
    @Nullable Flight takeOff(@NotNull Task task, int more) {
        ChunkLedger.Place place = task.place;
        ReadAhead ahead = startReading(place, more) ? this.readAhead : null;
        ChunkReader reader = new ChunkReader(this.regions, ahead, null, this.live, this.ledger, sought());
        Map<ChunkPlace, List<ChunkSection>> chunks = new HashMap<>();
        Set<ChunkPlace> built = this.waiting.take(place);
        try {
            for (ChunkPlace chunk : chunksOf(place)) {
                if (this.isStopped.getAsBoolean()) {
                    return null;
                }
                chunks.put(chunk, reader.read(chunk.x(), chunk.z()));
            }
        } catch (RuntimeException ex) {
            leaveOut(place, ex);
            return null;
        } finally {
            letGoOfFiles();
            // The ledger knows these as they are now, so others that show them otherwise have to be drawn again
            long now = System.currentTimeMillis();
            reader.changed().forEach(chunk -> wait(chunk, place, now));
            askForDetails(reader);
        }
        if (isTriedAgain(place, reader)) {
            return null;
        }
        takeLamps(reader);
        Flight flight = new Flight(this, place, new PatchView(place.x(), place.z(), this.world.sight(),
                this.ledger.cut(place) == LandCut.WHOLE ? null : this.cut.leftOut(place.x(), place.z())), built, chunks, reader.found());
        this.flights.put(place, flight);
        return flight;
    }

    /**
     * Writes down what another thread has built.
     *
     * @param patch   null when that failed
     * @param failure null when it did not
     * @param cost    the processor time it took, in milliseconds
     * @return whether the patch is drawn now
     */
    boolean land(@NotNull Flight flight, @Nullable Patch patch, @Nullable RuntimeException failure, long cost,
                 @NotNull Shapes shapes) {
        ChunkLedger.Place place = flight.place();
        // Otherwise it has to look different by now, and will be drawn again as a whole
        if (!this.flights.remove(place, flight)) {
            return false;
        }
        boolean isDrawn = false;
        try {
            if (failure != null) {
                throw failure;
            }
            isDrawn = store(place, flight.view(), patch, flight.packed(), flight.built(), flight.found(), false, shapes);
        } catch (RuntimeException ex) {
            leaveOut(place, ex);
        }
        long now = System.currentTimeMillis();
        this.waiting.rest(place, now, cost);
        if (isDrawn) {
            flight.late().forEach(chunk -> this.waiting.add(place, chunk, now, 0));
        } else if (!flight.late().isEmpty()) {
            // Whatever was wrong with it may be gone
            this.broken.remove(place);
        }
        return isDrawn;
    }

    private boolean drawPatch(@NotNull ChunkLedger.Place place, @NotNull Set<ChunkPlace> built, boolean isChange,
                              @Nullable ReadAhead ahead, @NotNull PatchBuilder builder, @NotNull Shapes shapes) {
        // Threads that read ahead keep what the next patches need themselves
        ChunkReader chunks = new ChunkReader(this.regions, ahead, isChange || ahead != null ? null : this.shared, this.live,
                this.ledger, isChange ? Sought.NOTHING : sought());
        // Taken away, so that a view that is only half up to date is never used again
        PatchView known = isChange ? this.views.take(place) : null;
        int cut = this.ledger.cut(place);
        if (!isChange && ahead == null && cut != LandCut.NOTHING) {
            chunksOf(place).stream().map(ReadAhead::regionOf).distinct().forEach(region -> this.whole.bring(region, this.regions::readWhole));
        }
        PatchView view = known == null ? new PatchView(place.x(), place.z(), this.world.sight(),
                cut == LandCut.WHOLE ? null : this.cut.leftOut(place.x(), place.z())) : known;
        PatchBuilder.Chunks source = (x, z) -> {
            goOn();
            return cut == LandCut.NOTHING ? List.of() : chunks.read(x, z);
        };
        Patch patch;
        try {
            patch = known == null ? builder.build(view, source) : builder.update(view, built, source);
            goOn();
        } catch (CancellationException ex) {
            // The ledger knows these as they are now, but no patch shows them
            chunks.changed().forEach(chunk -> wait(chunk, null, System.currentTimeMillis()));
            askForDetails(chunks);
            throw ex;
        }
        long now = System.currentTimeMillis();
        for (ChunkPlace chunk : chunks.changed()) {
            // With a view, only what was built is drawn: something else that is different is up next
            wait(chunk, known == null || built.contains(chunk) ? place : null, now);
        }
        askForDetails(chunks);
        takeLamps(chunks);
        return !isTriedAgain(place, chunks) && store(place, view, patch, Map.of(), built, chunks.found(), isChange, shapes);
    }

    /** Returns how often it has failed by now. */
    private int fail(@NotNull ChunkLedger.Place place) {
        // It comes last from now on
        this.open.clear();
        return this.failed.merge(place, 1, Integer::sum);
    }

    /** Whether something could not be read, but may be when the patch has its next turn. */
    private boolean isTriedAgain(@NotNull ChunkLedger.Place place, @NotNull ChunkReader chunks) {
        if (chunks.failure() == null) {
            return false;
        }
        if (fail(place) < TRIES) {
            return true;
        }
        this.logger.log(Level.WARNING, "Could not read some chunks, so the map leaves them out.", chunks.failure());
        return false;
    }

    /**
     * Writes a patch down as it was built. Returns whether that worked.
     *
     * @param packed those of its files that are packed already
     * @param found  as {@link ChunkReader#found}
     */
    private boolean store(@NotNull ChunkLedger.Place place, @NotNull PatchView view, @NotNull Patch patch,
                          @NotNull Map<PieceStore.Key, byte[]> packed, @NotNull Set<ChunkPlace> built, @NotNull Map<ChunkPlace, WorldDetails.Found> found, boolean isChange, @NotNull Shapes shapes) {
        try {
            if (!isChange) {
                findDetails(place, found);
            }
            List<Piece> stands = drawProps(place, view);
            this.ledger.noteLooks(shapes.noteNames());
            this.models.noteNames();
            this.banners.noteDesigns();
            note(built);
            Collection<PieceStore.Key> changed = this.store.put(patch.pieces(), packed);
            this.pictures.note(changed);
            changed.addAll(this.store.put(stands));
            this.unsent.addAll(changed);
            this.isChangeUnsent |= isChange && !changed.isEmpty();
            for (Patch.Ground ground : patch.ground()) {
                this.ground.put(place.x(), place.z(), ground);
            }
            if (!isChange) {
                // Up to version 0.1.4 files from afar lost land when the map became larger, and all that is not touched stays as it is in them
                this.ground.touch(place.x(), place.z());
            }
            this.ledger.drawn().add(place);
            if (this.light != null && !isChange) {
                this.light.finish(place, this.ledger.drawn()::contains, System.currentTimeMillis());
            }
            if (isChange) {
                this.views.keep(place, view, System.currentTimeMillis());
            }
            if (this.ground.hasLost()) {
                drawLostLand();
            }
            this.failed.remove(place);
            this.broken.remove(place);
            this.isUnsaved = true;
            return true;
        } catch (IOException ex) {
            fail(place);
            // What was written before that counts as the same the next time
            this.pictures.touch(place.x(), place.z());
            this.logger.log(Level.WARNING, "Could not write a file of the map. Trying again later.", ex);
            return false;
        }
    }

    private void takeLamps(@NotNull ChunkReader chunks) {
        if (this.light != null) {
            this.light.take(chunks.lamps());
        }
    }

    /** Brings together what stands in new land before it shows, or it would be drawn once more for that. */
    private void findDetails(@NotNull ChunkLedger.Place place, @NotNull Map<ChunkPlace, WorldDetails.Found> found) {
        if (this.rules.details().isEmpty()) {
            return;
        }
        this.details.find(found);
        List<ChunkPlace> chunks = IntStream.range(0, CHUNKS * CHUNKS).mapToObj(i -> new ChunkPlace(place.x() * CHUNKS + i % CHUNKS, place.z() * CHUNKS + i / CHUNKS)).toList();
        this.entities.findIn(chunks, this.isStopped);
        chunks.forEach(chunk -> this.ledger.noteProps(new ChunkLedger.Place(chunk.x(), chunk.z()), numberOf(chunk)));
    }

    /** Has the chunks of this patch read, and then those of so many patches after it. Returns whether that worked. */
    private boolean startReading(@NotNull ChunkLedger.Place place, int more) {
        if (this.ledger.cut(place) == LandCut.NOTHING) {
            return false;
        }
        Set<ChunkPlace> chunks = new LinkedHashSet<>(chunksOf(place));
        this.open.stream().filter(patch -> !patch.equals(place) && isOpen(patch) && this.ledger.cut(patch) != LandCut.NOTHING).limit(more)
                .forEach(patch -> chunks.addAll(chunksOf(patch)));
        chunks.removeIf(this.live::holds);
        try {
            this.readAhead.need(chunks);
            return true;
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Reads this patch without other threads", ex);
            return false;
        }
    }

    private static @NotNull List<ChunkPlace> chunksOf(@NotNull ChunkLedger.Place patch) {
        List<ChunkPlace> all = new ArrayList<>();
        for (int z = -MARGIN; z < CHUNKS + MARGIN; z++) {
            for (int x = -MARGIN; x < CHUNKS + MARGIN; x++) {
                all.add(new ChunkPlace(patch.x() * CHUNKS + x, patch.z() * CHUNKS + z));
            }
        }
        return all;
    }

    /** What is being built now is thrown away. Those patches are drawn again. */
    void forgetFlights() {
        this.flights.clear();
    }

    /** Gives back the memory that only reading, drawing and packing need. */
    void relax() {
        this.readAhead.clear();
        this.whole.clear();
        this.regions.relax();
        this.details.relax();
        this.entities.relax();
        this.store.relax();
        this.ground.relax();
        if (this.light != null) {
            this.light.relax();
        }
    }

    /** Writes down what is only in memory, and lets go of all files. Nobody may use it after that. */
    void close(long now) {
        save(now);
        relax();
        try {
            this.regions.close();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Could not close a file of the world", ex);
        }
        if (this.light != null) {
            this.light.close();
        }
        this.details.close(now);
        this.entities.close(now);
    }

    /** Drawing may end wherever this is called. */
    private void goOn() {
        if (this.isStopped.getAsBoolean()) {
            throw new CancellationException("The map is stopped");
        }
    }

    /** Has to come before pieces are written that show something the server may still lose. */
    private void note(@NotNull Set<ChunkPlace> chunks) throws IOException {
        List<ChunkPlace> fresh = chunks.stream().filter(chunk -> !this.noted.contains(chunk)).toList();
        this.ahead.add(fresh.stream().flatMapToInt(chunk -> IntStream.of(chunk.x(), chunk.z()))
                .toArray());
        this.noted.addAll(fresh);
    }

    /** Has to come before pieces with new kinds of block are written. */
    @FunctionalInterface
    interface Shapes {

        /** Returns how all those with a name on disk look: the next start knows of no others. */
        @NotNull DrawnLooks noteNames() throws IOException;
    }

    private long showDue() {
        return this.lastShown + (this.isChangeUnsent ? SHOW_CHANGE_EVERY : SHOW_LAND_EVERY);
    }

    /**
     * Tells what pages have to load again, when it is time for that.
     *
     * @param listener when it throws, it gets the same once more later, with whatever is new by then
     */
    void show(long now, @NotNull Consumer<MapWorker.Change> listener) {
        try {
            if (isChangedAfar() && now >= this.lastGround + SHOW_GROUND_EVERY) {
                this.lastGround = now;
                drawFromAfar(false);
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not write the distant view of the map. Trying again later.", ex);
        }
        if (!this.areLooksUnsent && this.unsentTops.isEmpty() && (this.unsent.isEmpty() || now < showDue())) {
            return;
        }
        this.lastShown = now;
        listener.accept(new MapWorker.Change(this.world.id(),
                this.unsent.stream().map(this.store::stateOf).toList(), this.unsentTops,
                this.store.version()));
        this.unsent.clear();
        this.unsentTops = new HeightNews();
        this.isChangeUnsent = false;
        this.areLooksUnsent = false;
    }

    /** @param isAll whether also what did not change, but may be behind in its files. Needed before anything is saved */
    private void drawFromAfar(boolean isAll) throws IOException {
        do {
            if (this.ground.hasLost()) {
                // Before its files are written without that land, or a kill in between would leave it empty for good
                drawLostLand();
            }
            GroundMap.Drawn drawn = isAll ? this.ground.draw() : this.ground.drawChanged();
            this.unsent.addAll(drawn.files());
            this.unsentTops.addAll(drawn.tops());
        } while (this.ground.hasLost());
        this.unsent.addAll(this.pictures.draw(this.store));
    }

    /**
     * Takes away some of the land that is outside the map by now. Returns whether there may be more. What cannot be deleted
     * is found again after the next start.
     */
    boolean trim() {
        try {
            if (this.outside == null) {
                this.outside = new ArrayDeque<>();
                List<PieceStore.State> files = findOutside();
                // Only now, so that no file goes as long as the land from afar may still show it
                this.outside.addAll(files);
                return !files.isEmpty();
            }
            for (int i = 0; i < TRIM && !this.outside.isEmpty(); i++) {
                PieceStore.State file = this.outside.poll();
                if (this.store.remove(file.key(), file.pieces())) {
                    this.pictures.note(Set.of(file.key()));
                    this.unsent.add(file.key());
                    this.isUnsaved = true;
                }
                if (this.outside.isEmpty()) {
                    this.logger.info("Deleted everything outside the new area of the map of " + this.world.id() + ".");
                }
            }
            return !this.outside.isEmpty();
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not delete everything outside the new area of the map. Trying again after the next start.", ex);
            return true;
        }
    }

    /** Finds the files with land outside the map, and which of their pieces that are, and takes it off the land from afar. */
    private @NotNull List<PieceStore.State> findOutside() throws IOException {
        if (this.light != null) {
            this.light.trim();
        }
        List<PieceStore.State> files = new ArrayList<>();
        Set<ChunkLedger.Place> gone = new HashSet<>();
        for (int level : new int[] {0, 1, 2, PropWriter.LEVEL, Picture.FIRST}) {
            // Pieces of the pictures are as wide as a patch, and those of props as wide as the finest
            int across = level == Picture.FIRST ? 1 : Patch.SIZE / (Piece.CELLS << (level == PropWriter.LEVEL ? 0 : level));
            for (PieceStore.State file : this.store.filesOf(level)) {
                int pieces = 0;
                for (int i = 0; i < 4; i++) {
                    ChunkLedger.Place patch = new ChunkLedger.Place(Math.floorDiv(file.key().x() * 2 + (i & 1), across),
                            Math.floorDiv(file.key().z() * 2 + (i >> 1), across));
                    if ((file.pieces() >> i & 1) == 1 && !this.area.holds(patch.x(), patch.z())) {
                        pieces |= 1 << i;
                        gone.add(patch);
                    }
                }
                if (pieces != 0) {
                    files.add(new PieceStore.State(file.key(), pieces, file.version()));
                }
            }
        }
        List<PieceStore.Key> beyond = this.ground.filesBeyond();
        beyond.forEach(file -> files.add(this.store.stateOf(file)));
        if (!beyond.isEmpty()) {
            this.ground.touchEdge();
        }
        for (ChunkLedger.Place patch : gone) {
            this.ground.remove(patch.x(), patch.z());
        }
        if (!files.isEmpty()) {
            // Before those files go, as after a kill they alone tell what has to be taken off
            this.isUnsaved = true;
            drawFromAfar(true);
        }
        return files;
    }

    /** Looks for lamps for a moment. Returns whether there was still something to look at. */
    boolean light(long now) {
        return this.light != null && this.rules.hasNight() && this.light.goOn(now);
    }

    /** Looks for blocks with a look of their own, and for what stands there without being a block, for a moment. Returns whether there was still something to look at. */
    boolean lookForDetails(long now) {
        return this.details.goOn(now) || this.entities.goOn(now);
    }

    /** Goes on for a moment to make files smaller that were written in a hurry. Returns whether there was one. */
    boolean tidy(long now) {
        try {
            return this.store.tidy(now);
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not compress a file of the map, so it stays as it is.", ex);
            return true;
        }
    }

    boolean isSaveDue(long now) {
        return isSaveDue(now, this.saveTook);
    }

    /** @param tookBefore how many milliseconds it took the last time */
    boolean isSaveDue(long now, long tookBefore) {
        if (!this.isUnsaved || now - this.lastSave <= Math.clamp(tookBefore * SAVE_PAUSE, SAVE_LAND_EVERY, LONGEST_PAUSE)) {
            return false;
        }
        return this.left > 0 || now - this.lastSave > Math.max(SAVE_EVERY, this.ledger.bytes() / SAVED_AT_MOST);
    }

    /** Writes down everything that is only in memory. */
    void save(long now) {
        this.lastSave = now;
        if (!this.isUnsaved) {
            return;
        }
        long start = System.nanoTime();
        try {
            // Nobody would know after a restart which of the files from afar are behind
            drawFromAfar(true);
            this.store.save();
            // A start without them would draw patches again that show them
            this.details.save(now);
            this.entities.save(now);
            // Last, so that nothing counts as drawn that is not on disk yet
            this.ledger.save(this.waiting.patches());
            this.ahead.clear();
            this.noted.clear();
            this.isUnsaved = false;
            this.saveTook = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not save the map. Trying again later.", ex);
        }
    }
}
