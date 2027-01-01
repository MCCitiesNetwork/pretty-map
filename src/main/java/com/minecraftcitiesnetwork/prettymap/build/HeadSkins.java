package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.shape.HeadSkin;
import com.minecraftcitiesnetwork.prettymap.skin.SkinDownload;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.HeadBook;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Gets what the heads of players in all worlds wear, once each, and keeps it for good. What visitors look at comes first. */
public final class HeadSkins implements AutoCloseable {

    private static final int AT_ONCE = 2;
    /** Each takes less than a kilobyte, on the disk and in memory. */
    private static final int MOST = 20_000;
    private static final Duration RETRY = Duration.ofMinutes(30);
    /** Pages hear of the first skin at once, and of those that come soon after it together. */
    private static final Duration PAUSE = Duration.ofSeconds(1);
    private static final long LOOK_EVERY = 60_000;

    private final HeadBook book;
    private final SkinDownload download = new SkinDownload();
    private final Supplier<SkinWebsites> websites;
    private final Consumer<Collection<Integer>> news;
    private final Logger logger;
    private final ExecutorService threads = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("PrettyMap skins").factory());
    /** All that are not here, by their numbers. */
    private final Map<Integer, String> missing = new HashMap<>();
    /** Those of them that are fetched next, in this order, and those that are just being fetched. */
    private final LinkedHashSet<String> waiting = new LinkedHashSet<>();
    private final Set<String> underWay = new HashSet<>();
    /** Those that failed, and when they may be tried again. */
    private final Map<String, Instant> notBefore = new HashMap<>();
    private @Nullable SkinWebsites asked;
    /** Those that have come and that pages have not heard of. */
    private final List<Integer> arrived = new ArrayList<>();
    private boolean isTelling;
    private long lastLook;
    private volatile boolean hasWarned;
    private volatile boolean isFull;

    /**
     * @param folder   of the map
     * @param websites who is asked, and may be others each time
     * @param news     hears the numbers of skins that have come, on any thread
     */
    public HeadSkins(@NotNull Path folder, @NotNull Supplier<SkinWebsites> websites, @NotNull Consumer<Collection<Integer>> news, @NotNull Logger logger) throws IOException {
        this.book = new HeadBook(folder.resolve("heads.bin"), HeadSkin.BYTES);
        this.websites = websites;
        this.news = news;
        this.logger = logger;
        this.isFull = this.book.count() >= MOST;
    }

    /** Sends for a skin, unless it is here. @param skin as in {@link BlockDetail#skin} */
    synchronized void want(@NotNull String skin) {
        if (!this.book.holds(skin) && this.book.hasRoomFor(skin) && this.missing.putIfAbsent(HeadBook.numberOf(skin), skin) == null) {
            lineUp(List.of(skin));
        }
    }

    /** Whether its number stands for this skin. Not when another one had the same number before, which is so rare that the second one simply never shows. */
    synchronized boolean hasNumber(@NotNull String skin) {
        String first = this.missing.get(HeadBook.numberOf(skin));
        return first == null ? this.book.hasRoomFor(skin) : first.equals(skin);
    }

    /** Has to be called now and then, as other websites may be asked by now, or one may know what it did not. */
    synchronized void lookAgain(long now) {
        if (now - this.lastLook >= LOOK_EVERY) {
            this.lastLook = now;
            lineUp(this.missing.values());
        }
    }

    private void lineUp(@NotNull Collection<String> skins) {
        SkinWebsites sites = this.websites.get();
        if (!sites.equals(this.asked)) {
            this.asked = sites;
            this.notBefore.clear();
        }
        Instant now = Instant.now();
        for (String skin : skins) {
            if (!this.isFull && sites.canTell(skin.startsWith(BlockDetail.PLAYER)) && !this.underWay.contains(skin) && !now.isBefore(this.notBefore.getOrDefault(skin, now))) {
                this.waiting.add(skin);
            }
        }
        for (int i = this.underWay.size(); i < Math.min(AT_ONCE, this.underWay.size() + this.waiting.size()); i++) {
            this.threads.execute(this::fetchAll);
        }
    }

    synchronized boolean isComing(@NotNull String skin) {
        return this.waiting.contains(skin) || this.underWay.contains(skin);
    }

    private synchronized @Nullable String next() {
        if (this.underWay.size() >= AT_ONCE || this.waiting.isEmpty() || this.threads.isShutdown()) {
            return null;
        }
        String skin = this.waiting.removeFirst();
        this.underWay.add(skin);
        return skin;
    }

    private void fetchAll() {
        for (String skin = next(); skin != null; skin = next()) {
            fetch(skin, this.websites.get());
        }
    }

    private void fetch(@NotNull String skin, @NotNull SkinWebsites sites) {
        boolean isPlayer = skin.startsWith(BlockDetail.PLAYER);
        // The owner may have switched it off meanwhile
        boolean canCome = sites.canTell(isPlayer);
        try {
            if (canCome) {
                String id = isPlayer ? this.download.skinOf(skin.substring(BlockDetail.PLAYER.length()), sites) : skin.substring(BlockDetail.SKIN.length());
                keep(skin, HeadSkin.of(this.download.skin(id, sites)));
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(this.hasWarned ? Level.FINE : Level.WARNING,
                    "Could not get the skin of a head, so it looks like all others for now: " + ex.getMessage());
            this.hasWarned = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            end(skin, canCome);
        }
    }

    private synchronized void end(@NotNull String skin, boolean wasAsked) {
        this.underWay.remove(skin);
        if (!this.book.holds(skin)) {
            if (wasAsked) {
                this.notBefore.put(skin, Instant.now().plus(RETRY));
            }
            return;
        }
        this.missing.remove(HeadBook.numberOf(skin));
        this.arrived.add(HeadBook.numberOf(skin));
        if (!this.isTelling && !this.threads.isShutdown()) {
            this.isTelling = true;
            this.threads.execute(this::tell);
        }
    }

    private void tell() {
        try {
            for (List<Integer> all = takeArrived(); !all.isEmpty(); all = takeArrived()) {
                this.news.accept(all);
                Thread.sleep(PAUSE);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized @NotNull List<Integer> takeArrived() {
        List<Integer> all = List.copyOf(this.arrived);
        this.arrived.clear();
        this.isTelling = !all.isEmpty();
        return all;
    }

    private void keep(@NotNull String skin, byte @NotNull [] dots) throws IOException {
        if (!this.book.put(skin, dots)) {
            this.logger.fine("Another skin has the same number as " + skin);
        }
        if (this.book.count() >= MOST && !this.isFull) {
            this.isFull = true;
            this.logger.warning("The map knows " + MOST + " skins of heads. All further ones look like the usual head.");
        }
    }

    /** What the heads with these numbers look like, for a page. Those that are not here are empty, and come next. */
    public @NotNull MapFile read(@NotNull List<Integer> numbers) throws IOException {
        synchronized (this) {
            // The first one last, so that it is the first in the end
            for (int number : numbers.reversed()) {
                String skin = this.missing.get(number);
                if (skin != null && this.waiting.contains(skin)) {
                    this.waiting.addFirst(skin);
                }
            }
        }
        return this.book.read(numbers);
    }

    @Override
    public void close() {
        this.threads.shutdownNow();
        this.download.close();
    }
}
