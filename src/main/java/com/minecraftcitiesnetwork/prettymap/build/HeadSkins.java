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
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Gets what the heads of players in all worlds wear, once each, and keeps it for good. */
public final class HeadSkins implements AutoCloseable {

    private static final int AT_ONCE = 2;
    /** Each takes less than a kilobyte, on the disk and in memory. */
    private static final int MOST = 20_000;
    private static final Duration RETRY = Duration.ofMinutes(30);

    private final HeadBook book;
    private final SkinDownload download = new SkinDownload();
    private final Supplier<SkinWebsites> websites;
    private final Logger logger;
    private final ExecutorService threads = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("PrettyMap skins").factory());
    private final Semaphore free = new Semaphore(AT_ONCE, true);
    /** Those on their way, and those that failed and may be tried again at a time. */
    private final Map<String, Instant> notBefore = new ConcurrentHashMap<>();
    private volatile int news;
    private volatile boolean hasWarned;
    private volatile boolean isFull;

    /**
     * @param folder   of the map
     * @param websites who is asked, and may be others each time
     */
    public HeadSkins(@NotNull Path folder, @NotNull Supplier<SkinWebsites> websites, @NotNull Logger logger) throws IOException {
        this.book = new HeadBook(folder.resolve("heads.bin"), HeadSkin.BYTES);
        this.websites = websites;
        this.logger = logger;
        this.isFull = this.book.count() >= MOST;
    }

    /** Is another number once a skin has come, or did not. */
    int news() {
        return this.news;
    }

    /** The number of a skin, or null while it is not here. Then it is sent for. @param skin as in {@link BlockDetail#skin} */
    @Nullable Integer number(@NotNull String skin) {
        if (this.book.holds(skin)) {
            return HeadBook.numberOf(skin);
        }
        SkinWebsites sites = this.websites.get();
        String wanted = wanted(skin, sites);
        Instant until = this.notBefore.get(wanted);
        boolean canCome = !this.isFull && sites.canTell(skin.startsWith(BlockDetail.PLAYER));
        if (canCome && (until == null || Instant.now().isAfter(until))) {
            this.notBefore.put(wanted, Instant.MAX);
            this.threads.execute(() -> fetch(skin, wanted, sites));
        }
        return null;
    }

    boolean isComing(@NotNull String skin) {
        return Instant.MAX.equals(this.notBefore.get(wanted(skin, this.websites.get())));
    }

    /** Another website may know what the one before did not. */
    private static @NotNull String wanted(@NotNull String skin, @NotNull SkinWebsites sites) {
        return skin + " " + sites.players() + " " + sites.skins();
    }

    private void fetch(@NotNull String skin, @NotNull String wanted, @NotNull SkinWebsites sites) {
        try {
            this.free.acquire();
            try {
                String id = skin.startsWith(BlockDetail.PLAYER) ? this.download.skinOf(skin.substring(BlockDetail.PLAYER.length()), sites)
                        : skin.substring(BlockDetail.SKIN.length());
                keep(skin, HeadSkin.of(this.download.skin(id, sites)));
            } finally {
                this.free.release();
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(this.hasWarned ? Level.FINE : Level.WARNING,
                    "Could not get the skin of a head, so it looks like all others for now: " + ex.getMessage());
            this.hasWarned = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            if (this.book.holds(skin)) {
                this.notBefore.remove(wanted);
            } else {
                this.notBefore.put(wanted, Instant.now().plus(RETRY));
            }
            tell();
        }
    }

    private synchronized void tell() {
        this.news++;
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

    /** What the heads with these numbers look like, for a page, or null when one of them is not here. */
    public @Nullable MapFile read(@NotNull Collection<Integer> numbers) throws IOException {
        return this.book.read(numbers);
    }

    @Override
    public void close() {
        this.threads.shutdownNow();
        this.download.close();
    }
}
