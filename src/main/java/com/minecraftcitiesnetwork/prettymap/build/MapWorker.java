package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.HeightNews;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the maps of all worlds up to date, on one thread of its own. So however many worlds there are, drawing never
 * takes more than its share of the processor. When that is more than one core, others read chunks for it. While drawing
 * rests to keep to that share, looking for changes and telling pages goes on.
 */
public final class MapWorker implements Runnable {

    /** How often to ask the server what is different in its memory. */
    private static final long NOTICE_EVERY = WorldDrawing.NOTICE_EVERY;
    /** How often to look for chunks that were saved again. */
    private static final long LOOK_EVERY = 5_000;
    private static final int ONE_CORE = 100;
    private static final long NANOS = 1_000_000;
    /** After something went wrong that nobody expected. */
    private static final long TRY_AGAIN = 1_000;
    /** The builder's large working memory goes when there was nothing to draw for so long. */
    private static final long KEEP_BUILDER = 60_000;
    /** The same for what reads the world and packs files while there is nothing to draw, as that is quicker to get again. */
    private static final long KEEP_ROOM = 5_000;

    /**
     * What open pages have to hear.
     *
     * @param files   those that are different now
     * @param tops    the heights that are others now
     * @param version the highest version that any file has now
     */
    public record Change(@NotNull String world, @NotNull List<PieceStore.State> files, @NotNull HeightNews tops,
                         int version) {
    }

    private final Packs packs;
    private Assets assets;
    private BlockShapes shapes;
    private final ShapeFiles shapeFiles;
    private final PropFiles propFiles;
    private final HeadSkins headSkins;
    private final BannerFiles bannerFiles;
    private final MapPictures mapPictures;
    private final SignFiles signFiles;
    private final DisplayFiles displayFiles;
    private final BooleanSupplier isServerBusy;
    private final Supplier<DrawingRules> wanted;
    /** What the owner had set at the last turn. */
    private DrawingRules rules = DrawingRules.USUAL;
    private final Consumer<Change> listener;
    private final Logger logger;
    private final Troubles troubles;

    /** What to do about worlds, in this order. */
    private sealed interface Order {
    }

    private record Removed(@NotNull String id) implements Order {
    }

    /** @param folder where its map lies */
    private record Added(@NotNull MapWorld world, @NotNull Path folder, @NotNull LiveChunks live,
                         @NotNull BooleanSupplier isWatched, @NotNull BiConsumer<PieceStore, GroundMap> whenOpen,
                         @NotNull Runnable whenTried) implements Order {
    }

    private final Queue<Order> orders = new ConcurrentLinkedQueue<>();
    private final List<WorldDrawing> worlds = new ArrayList<>();
    /** Of worlds that are not drawn as a whole, by their ids. */
    private final Map<String, Land> lands = new ConcurrentHashMap<>();
    /** Ids of worlds whose land is another one now. */
    private final Queue<String> landChanges = new ConcurrentLinkedQueue<>();
    /** What modules put into worlds, by their ids. */
    private final Map<String, Props> props = new ConcurrentHashMap<>();
    /** Ids of worlds in which another module does so now. */
    private final Queue<String> propChanges = new ConcurrentLinkedQueue<>();
    private final ReadThreads readers = new ReadThreads();
    private final ThreadMXBean clock = ManagementFactory.getThreadMXBean();
    private long readersWorked;
    /** For all work together, which new land has to wait for. */
    private final Pace pace = new Pace();
    /**
     * For drawing changes alone. Somebody may be watching them, so they do not wait because of new land. New land waits
     * longer instead, so all of it together keeps to its share.
     */
    private final Pace changePace = new Pace();
    private volatile boolean isStopped;
    private volatile boolean isPaused;
    /** Something happened that the thread should not sleep through. */
    private final Semaphore alarm = new Semaphore(0);
    /** They build new land while the map may use more than one core. */
    private final BuildThreads builders = new BuildThreads(this.alarm::release);
    private volatile boolean isRedrawWanted;
    private volatile int left;
    private volatile boolean hasCounted;
    private volatile int done;
    private volatile int missed;
    private volatile Progress progress = Progress.NONE;
    private final Forecast forecast = new Forecast();
    private volatile boolean hasEnded;
    private long lastLook;
    private long lastNotice;
    private long lastDraw;
    private long lastTidy;
    private PatchBuilder builder;

    /** @param rules what the owner has set. Asked again and again, as that may change */
    public MapWorker(@NotNull Packs packs, @NotNull ShapeFiles shapeFiles, @NotNull PropFiles propFiles, @NotNull HeadSkins headSkins, @NotNull BannerFiles bannerFiles,
                     @NotNull MapPictures mapPictures, @NotNull SignFiles signFiles, @NotNull DisplayFiles displayFiles, @NotNull BooleanSupplier isServerBusy, @NotNull Supplier<DrawingRules> rules,
                     @NotNull Consumer<Change> listener, @NotNull Logger logger) {
        this.packs = packs;
        this.shapeFiles = shapeFiles;
        this.propFiles = propFiles;
        this.headSkins = headSkins;
        this.bannerFiles = bannerFiles;
        this.mapPictures = mapPictures;
        this.signFiles = signFiles;
        this.displayFiles = displayFiles;
        this.isServerBusy = isServerBusy;
        this.wanted = rules;
        this.listener = listener;
        this.logger = logger;
        this.troubles = new Troubles(logger);
    }

    /** Draws a world no more. Its files stay. Any thread may call this, and {@link #add} it again after that. */
    public void remove(@NotNull String worldId) {
        this.orders.add(new Removed(worldId));
        this.alarm.release();
    }

    /**
     * Takes one more world on. Any thread may call this.
     *
     * @param folder    where its map lies
     * @param isWatched whether any page is open that shows it. Otherwise changes are drawn at leisure
     * @param whenOpen  gets the files of the map, before anything is drawn
     * @param whenTried runs after that, and also when the files cannot be opened
     */
    public void add(@NotNull MapWorld world, @NotNull Path folder, @NotNull LiveChunks live,
             @NotNull BooleanSupplier isWatched, @NotNull BiConsumer<PieceStore, GroundMap> whenOpen,
             @NotNull Runnable whenTried) {
        this.orders.add(new Added(world, folder, live, isWatched, whenOpen, whenTried));
    }

    /**
     * Draws only a part of a world from now on. What lies beyond goes from the map. The world may come later, and then
     * starts like that. Any thread may call this.
     *
     * @param land null for all of it
     */
    public void showOnly(@NotNull String worldId, @Nullable Land land) {
        if (land == null) {
            this.lands.remove(worldId);
        } else {
            this.lands.put(worldId, land);
        }
        this.landChanges.add(worldId);
    }

    /**
     * Shows what stands in a world without being a block. The world may come later. Any thread may call this.
     *
     * @param props null for nothing
     */
    public void showProps(@NotNull String worldId, @Nullable Props props) {
        if (props == null) {
            this.props.remove(worldId);
        } else {
            this.props.put(worldId, props);
        }
        this.propChanges.add(worldId);
    }

    /** Draws everything anew, while the old map stays on show. */
    public void redrawAll() {
        this.isRedrawWanted = true;
    }

    /** Leaves the map as it is until this is called with false. What is built meanwhile is noted, and drawn then. Any thread may call this. */
    public void pause(boolean isPaused) {
        this.isPaused = isPaused;
    }

    public boolean isPaused() {
        return this.isPaused;
    }

    /**
     * Ends the drawing at the next chunk, and then writes down what is only in memory. Interrupting the thread instead
     * would shut whatever file it has open, down to the models of blocks. Any thread may call this.
     */
    public void stop() {
        this.isStopped = true;
        this.alarm.release();
    }

    private boolean isStopped() {
        return this.isStopped;
    }

    /** Patches of all worlds that still have to be drawn. It says nothing before {@link #hasCounted}. */
    public int left() {
        return this.left;
    }

    /** Whether it knows by now how many patches are left. Opening a very large world takes some seconds. */
    public boolean hasCounted() {
        return this.hasCounted;
    }

    /** Whether new land has to wait, as the server needs its time for other things. */
    public boolean isWaiting() {
        return this.left > 0 && this.isServerBusy.getAsBoolean();
    }

    /** Whether nothing is drawn any more until the next start: the map was stopped, or could not go on. */
    public boolean hasEnded() {
        return this.hasEnded;
    }

    /** Whether something went wrong in the last minute that is tried again. */
    public boolean isInTrouble() {
        return this.troubles.isRecent(System.currentTimeMillis());
    }

    /** Changes that were only found after the server had saved them. */
    public int missed() {
        return this.missed;
    }

    /** How far each world is, and how long the rest will probably take. Any thread may ask. */
    public @NotNull Progress progress() {
        return this.progress;
    }

    /** Patches drawn since the start. */
    public int done() {
        return this.done;
    }

    @Override
    public void run() {
        try {
            readPacks();
            while (!isStopped()) {
                try {
                    turn();
                } catch (RuntimeException ex) {
                    this.troubles.note("Could not continue drawing.", ex, System.currentTimeMillis());
                    rest(TRY_AGAIN);
                }
            }
        } catch (InterruptedException ex) {
            // Not marked again, as that would keep the last files from being written. The thread ends here anyway
            this.logger.log(Level.FINE, "The map was interrupted", ex);
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "The map stopped updating. Restart the server to start it again.", ex);
        } finally {
            this.hasEnded = true;
            saveWorlds();
            this.builders.close();
            this.readers.close();
            closeAssets();
        }
    }

    /** Finds out how blocks look, and draws everything anew where that makes a difference. */
    private void readPacks() throws IOException {
        Assets next = this.packs.open();
        BlockShapes read;
        try {
            read = this.packs.shapes(next, this.shapes == null ? this.shapeFiles.known() : this.shapes.names());
            this.shapeFiles.start(read);
            this.propFiles.start(next);
            this.bannerFiles.start(next);
            this.signFiles.follow(this.rules.hasSigns(), next);
            this.displayFiles.follow(this.rules.hasTexts(), next);
        } catch (IOException | RuntimeException ex) {
            next.close();
            throw ex;
        }
        closeAssets();
        this.assets = next;
        this.shapes = read;
        this.builder = null;
        for (WorldDrawing world : this.worlds) {
            world.showLooks(read);
            world.compareLooks(read);
        }
    }

    private void closeAssets() {
        try {
            if (this.assets != null) {
                this.assets.close();
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not close a resource pack.", ex);
        }
    }

    private void readPacksAgain() throws InterruptedException {
        // Blocks that they meet from here on would get numbers that the new shapes do not know of
        this.builders.settle();
        this.worlds.forEach(WorldDrawing::forgetFlights);
        try {
            readPacks();
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not read the new resource pack, so the old one stays.", ex);
        }
    }

    private void turn() throws InterruptedException {
        if (this.packs.isOther()) {
            readPacksAgain();
        }
        // First, as worlds that open by other rules would forget what the owner wants to keep
        followRules();
        followOrders();
        for (String id = this.landChanges.poll(); id != null; id = this.landChanges.poll()) {
            for (WorldDrawing world : this.worlds) {
                if (world.id().equals(id)) {
                    world.showOnly(this.lands.get(id));
                }
            }
        }
        for (String id = this.propChanges.poll(); id != null; id = this.propChanges.poll()) {
            for (WorldDrawing world : this.worlds) {
                if (world.id().equals(id)) {
                    world.showProps(this.props.getOrDefault(id, Props.NONE));
                }
            }
        }
        long now = System.currentTimeMillis();
        if (this.isRedrawWanted) {
            this.isRedrawWanted = false;
            each("draw anew", world -> {
                world.redraw();
                // At once: the next start would not know of it, and take blocks that have changed since for those on the map
                world.save(now);
            });
        }
        if (now - this.lastNotice >= NOTICE_EVERY) {
            this.lastNotice = now;
            each("look for changes in", world -> {
                if (world.isNoticeDue(now)) {
                    world.notice(now);
                }
            });
        }
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            each("look at the saved files of", world -> {
                if (world.look(now)) {
                    this.lastLook = 0;
                }
            });
        }
        boolean isBusy = this.isServerBusy.getAsBoolean();
        boolean isPaused = this.isPaused;
        int percent = this.rules.shareNow(isBusy);
        int atOnce = BuildThreads.count(percent);
        landAll(percent, atOnce);
        if (this.builders.busy() == 0 && BuildThreads.count(this.rules.share()) < 2) {
            // The share is a smaller one now
            this.builders.relax();
        }
        WorldDrawing.Task next = next(now);
        // With all builders at work, new land has to wait until one of them is done
        boolean isIdle = isPaused || next == null
                || !next.isChange() && (isBusy || atOnce > 1 && this.builders.busy() >= atOnce);
        long wait = isIdle ? 0 : (next.isChange() ? this.changePace : this.pace).left(System.nanoTime(), percent);
        if (!isIdle && wait <= 0) {
            if (atOnce > 1 && next.world().canTakeOff(next)) {
                takeOff(next, percent, atOnce);
            } else {
                draw(next, percent);
            }
            return;
        }
        long start = System.nanoTime();
        long worked = this.clock.getCurrentThreadCpuTime();
        show();
        saveIfDue();
        // With nothing to draw there is time to take away land outside the map, to look for heads, banners, lamps and what somebody painted on maps, and to make the files smaller, for some milliseconds in each turn
        boolean hasTidied = next == null && !isPaused && this.worlds.stream().noneMatch(WorldDrawing::isPassing) && !isBusy && this.builders.busy() == 0 && this.pace.left(start, percent) <= 0
                && (lookAtMaps(now) || this.worlds.stream().anyMatch(world -> world.trim() || world.lookForDetails(now) || world.light(now) || world.tidy(now)));
        if (!isIdle || hasTidied) {
            this.pace.add(start, this.clock.getCurrentThreadCpuTime() - worked, percent);
        }
        if (hasTidied) {
            this.lastTidy = now;
        }
        if (isIdle && this.builders.busy() == 0 && now - this.lastDraw > KEEP_BUILDER) {
            // Again in each turn, as whoever looks for changes may have some of it by now. After a large map was drawn, its files are packed for an hour, and that needs none of this
            this.builder = null;
            this.builders.relax();
            this.shapes.relax();
            this.assets.relax();
            if (now - this.lastTidy > KEEP_ROOM) {
                this.worlds.forEach(WorldDrawing::relax);
            }
        }
        long due = Math.min(this.lastNotice + NOTICE_EVERY,
                this.worlds.stream().mapToLong(WorldDrawing::newsDue).min().orElse(Long.MAX_VALUE));
        if (!isIdle) {
            due = Math.min(due, now + Math.ceilDiv(wait, NANOS));
        } else if (hasTidied) {
            long end = System.nanoTime();
            due = Math.min(due, System.currentTimeMillis() + Math.ceilDiv(this.pace.left(end, percent), NANOS));
        }
        if (!isPaused && (isIdle || !next.isChange())) {
            // Otherwise one is due already, and only has to wait for its turn or for the end of the pause
            due = Math.min(due, this.worlds.stream().mapToLong(WorldDrawing::changeDue).min().orElse(Long.MAX_VALUE));
        }
        rest(Math.clamp(due - System.currentTimeMillis(), 1, NOTICE_EVERY));
    }

    /** Returns whether there was anything to do. */
    private boolean lookAtMaps(long now) {
        return this.mapPictures.goOn(now, !this.rules.hasMaps() ? null : !this.mapPictures.isDue(now) ? List.of()
                : this.worlds.stream().flatMap(world -> world.mapsInFrames().stream()).toList());
    }

    private void followRules() {
        DrawingRules now = this.wanted.get();
        if (!now.equals(this.rules)) {
            this.rules = now;
            this.signFiles.follow(now.hasSigns(), this.signFiles.hasLetters() ? null : this.assets);
            this.displayFiles.follow(now.hasTexts(), this.displayFiles.hasLetters() ? null : this.assets);
            this.worlds.forEach(world -> world.follow(now, System.currentTimeMillis()));
        }
    }

    /** Every world grows from its middle outwards, so that none has to wait for another to be finished. */
    private @Nullable WorldDrawing.Task next(long now) {
        WorldDrawing.Task next = this.worlds.stream().map(world -> world.next(now)).filter(Objects::nonNull)
                .min(Comparator.comparingDouble(WorldDrawing.Task::rank)).orElse(null);
        this.left = this.worlds.stream().mapToInt(WorldDrawing::left).sum();
        this.hasCounted = this.orders.isEmpty() && this.worlds.stream().allMatch(WorldDrawing::hasCounted);
        this.missed = this.worlds.stream().mapToInt(WorldDrawing::missed).sum();
        if (this.isPaused || !this.hasCounted) {
            this.forecast.forget();
        }
        this.progress = new Progress(this.worlds.stream().map(WorldDrawing::progress).toList(),
                this.isPaused || !this.hasCounted ? Forecast.UNKNOWN : this.forecast.after(now, this.left));
        return next;
    }

    private void draw(@NotNull WorldDrawing.Task task, int percent) {
        long start = System.nanoTime();
        long worked = this.clock.getCurrentThreadCpuTime();
        if (this.builder == null) {
            this.builder = new PatchBuilder(this.shapes);
        }
        if (task.world().draw(task, this.builder, () -> this.shapeFiles.noteNames(this.shapes),
                percent > ONE_CORE)) {
            this.done++;
        }
        if (task.isChange()) {
            this.changePace.add(start, this.clock.getCurrentThreadCpuTime() - worked, percent);
        }
        show();
        saveIfDue();
        this.lastDraw = System.currentTimeMillis();
        addToPace(start, this.clock.getCurrentThreadCpuTime() - worked, percent);
    }

    /** Hands new land to one of the builders. This thread reads its chunks before, and writes the pieces after. */
    private void takeOff(@NotNull WorldDrawing.Task task, int percent, int count) {
        long start = System.nanoTime();
        long worked = this.clock.getCurrentThreadCpuTime();
        this.readers.keepAheadOf(count);
        Flight flight = task.world().takeOff(task, count);
        if (flight != null) {
            this.builders.submit(flight, this.shapes, count);
        }
        this.lastDraw = System.currentTimeMillis();
        addToPace(start, this.clock.getCurrentThreadCpuTime() - worked, percent);
    }

    /** Writes down all that the builders have finished. */
    private void landAll(int percent, int count) {
        for (BuildThreads.Built built = this.builders.poll(); built != null; built = this.builders.poll()) {
            long worked = this.clock.getCurrentThreadCpuTime();
            if (built.failure() instanceof Error error) {
                throw error;
            }
            try {
                if (built.flight().world().land(built.flight(), built.patch(), (RuntimeException) built.failure(),
                        built.worked() / NANOS, () -> this.shapeFiles.noteNames(this.shapes))) {
                    this.done++;
                }
            } finally {
                this.builders.giveBack(built, count);
            }
            show();
            saveIfDue();
            this.lastDraw = System.currentTimeMillis();
            addToPace(built.flight().start(), built.worked() + this.clock.getCurrentThreadCpuTime() - worked, percent);
        }
    }

    /** Counts what this thread did for new land, and what the readers did in the meantime. */
    private void addToPace(long start, long worked, int percent) {
        long byReaders = this.readers.worked();
        this.pace.add(this.builders.since(start), worked + byReaders - this.readersWorked, percent);
        this.readersWorked = byReaders;
    }

    /** Ends early when the map is stopped, or when a builder is done. */
    private void rest(long millis) throws InterruptedException {
        if (this.alarm.tryAcquire(millis, TimeUnit.MILLISECONDS)) {
            this.alarm.drainPermits();
        }
    }

    private void followOrders() throws InterruptedException {
        for (Order next = this.orders.poll(); next != null; next = this.orders.poll()) {
            this.hasCounted = false;
            this.forecast.forget();
            switch (next) {
                case Added added -> open(added);
                case Removed removed -> close(removed.id);
            }
        }
    }

    private void close(@NotNull String id) throws InterruptedException {
        // What is being built now may belong to it
        this.builders.settle();
        this.worlds.forEach(WorldDrawing::forgetFlights);
        this.worlds.removeIf(world -> {
            boolean isIt = world.id().equals(id);
            if (isIt) {
                world.close(System.currentTimeMillis());
                this.signFiles.close(world.store());
                this.displayFiles.close(world.store());
            }
            return isIt;
        });
    }

    private void open(@NotNull Added next) {
        try {
            WorldDrawing drawing = new WorldDrawing(next.world, next.folder, next.live, next.isWatched, this.propFiles, this.headSkins, this.bannerFiles, this.mapPictures,
                    this.readers, this::isStopped, this.logger);
            drawing.follow(this.rules, System.currentTimeMillis());
            drawing.showLooks(this.shapes);
            drawing.compareLooks(this.shapes);
            drawing.showProps(this.props.getOrDefault(next.world.id(), Props.NONE));
            // Also when all of it is drawn, as that may have been otherwise before
            drawing.showOnly(this.lands.get(next.world.id()));
            this.worlds.add(drawing);
            this.signFiles.open(drawing.store(), drawing.signs());
            this.displayFiles.open(drawing.store(), drawing.texts());
            next.whenOpen.accept(drawing.store(), drawing.ground());
            this.lastLook = 0;
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "Could not read the map of " + next.world.id() + ", so it is no longer updated.", ex);
        } finally {
            next.whenTried.run();
        }
    }

    /** Tells pages what is new. */
    private void show() {
        long now = System.currentTimeMillis();
        each("show what is new in", world -> world.show(now, this.listener));
    }

    private void saveIfDue() {
        long now = System.currentTimeMillis();
        if (this.worlds.stream().noneMatch(world -> world.isSaveDue(now))) {
            return;
        }
        try {
            this.shapeFiles.showIfGrown();
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not write the shapes of blocks for the page. Trying again later.", ex);
        }
        each("save the map of", world -> {
            if (world.isSaveDue(now)) {
                world.save(now);
            }
        });
    }

    private void saveWorlds() {
        long now = System.currentTimeMillis();
        each("save the map of", world -> world.save(now));
    }

    /**
     * Does something for every world. When that goes wrong for one of them, the others go on, and it is tried again when
     * it is due the next time.
     */
    private void each(@NotNull String what, @NotNull Consumer<WorldDrawing> work) {
        for (WorldDrawing world : this.worlds) {
            try {
                work.accept(world);
            } catch (RuntimeException ex) {
                this.troubles.note("Could not " + what + " " + world.id() + ".", ex, System.currentTimeMillis());
            }
        }
    }
}
