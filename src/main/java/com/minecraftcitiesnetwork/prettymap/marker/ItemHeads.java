package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.skin.SkinAddress;
import com.minecraftcitiesnetwork.prettymap.skin.SkinDownload;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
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

/**
 * Gets the skins of heads, and keeps them on disk. Most heads say themselves which skin they have. Of the others only the player is
 * known, so a website says it. For modules.
 */
public final class ItemHeads implements AutoCloseable {

    private static final int AT_ONCE = 2;
    private static final Duration KEEP = Duration.ofDays(60);
    private static final Duration RETRY = Duration.ofMinutes(30);

    private final Path folder;
    private final Supplier<SkinWebsites> websites;
    private final Runnable whenHere;
    private final Logger logger;
    private final SkinDownload download = new SkinDownload();
    private final ExecutorService threads = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("PrettyMap heads").factory());
    private final Semaphore free = new Semaphore(AT_ONCE, true);
    private final Map<String, byte[]> here = new ConcurrentHashMap<>();
    /** Those on their way, and those that failed and may be tried again at a time. */
    private final Map<String, Instant> notBefore = new ConcurrentHashMap<>();
    /** The ids of the skins of players, so that the website is asked only once for each. */
    private final Map<String, String> skinsOfPlayers = new ConcurrentHashMap<>();
    private volatile boolean hasWarned;

    /**
     * @param websites who is asked, and may be others each time
     * @param whenHere hears of each that has come, on any thread
     */
    public ItemHeads(@NotNull Path folder, @NotNull Supplier<SkinWebsites> websites, @NotNull Runnable whenHere, @NotNull Logger logger) {
        this.folder = folder;
        this.websites = websites;
        this.whenHere = whenHere;
        this.logger = logger;
        this.threads.execute(this::forgetOld);
    }

    /**
     * The file of a skin if it is here. Otherwise null, and it is sent for. Never waits, and gives
     * each only once, as the picture made of it is kept.
     *
     * @param head as in {@link ItemIcon#head}
     */
    public byte @Nullable [] get(@NotNull String head) {
        byte[] skin = this.here.remove(head);
        if (skin != null) {
            return skin;
        }
        SkinWebsites sites = this.websites.get();
        // Another website may know what the one before did not
        String wanted = head + " " + sites.players() + " " + sites.skins();
        Instant until = this.notBefore.get(wanted);
        if ((until == null || Instant.now().isAfter(until)) && sites.canTell(head.startsWith(ItemIcon.PLAYER))) {
            this.notBefore.put(wanted, Instant.MAX);
            this.threads.execute(() -> fetchInTurn(head, wanted, sites));
        }
        return null;
    }

    private void fetchInTurn(@NotNull String head, @NotNull String wanted, @NotNull SkinWebsites sites) {
        try {
            this.free.acquire();
            try {
                this.here.put(head, fetch(head, wanted, sites));
                this.notBefore.remove(wanted);
            } finally {
                this.free.release();
            }
            this.whenHere.run();
        } catch (IOException | IllegalArgumentException ex) {
            this.notBefore.put(wanted, Instant.now().plus(RETRY));
            this.logger.log(this.hasWarned ? Level.FINE : Level.WARNING,
                    "Could not get the skin of a head, so it keeps the default icon: " + ex.getMessage());
            this.hasWarned = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private byte @NotNull [] fetch(@NotNull String head, @NotNull String wanted, @NotNull SkinWebsites sites) throws IOException, InterruptedException {
        String skin = this.skinsOfPlayers.get(wanted);
        if (skin != null) {
            return file(skin, sites);
        }
        if (head.startsWith(ItemIcon.PLAYER)) {
            skin = this.download.skinOf(head.substring(ItemIcon.PLAYER.length()), sites);
        } else {
            skin = SkinAddress.inProfile(head.substring(ItemIcon.TEXTURES.length()));
        }
        if (skin == null) {
            throw new IOException("nobody says where it is");
        }
        if (head.startsWith(ItemIcon.PLAYER)) {
            this.skinsOfPlayers.put(wanted, skin);
        }
        return file(skin, sites);
    }

    private byte @NotNull [] file(@NotNull String skin, @NotNull SkinWebsites sites) throws IOException, InterruptedException {
        Path file = this.folder.resolve(skin + ".png");
        if (Files.exists(file)) {
            return Files.readAllBytes(file);
        }
        byte[] picture = this.download.skin(skin, sites);
        Files.createDirectories(this.folder);
        // Nobody ever reads half a file
        Path fresh = Files.createTempFile(this.folder, skin, ".new");
        Files.write(fresh, picture);
        Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        return picture;
    }

    private void forgetOld() {
        if (Files.notExists(this.folder)) {
            return;
        }
        Instant oldest = Instant.now().minus(KEEP);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder, "*.{png,new}")) {
            for (Path file : files) {
                if (Files.getLastModifiedTime(file).toInstant().isBefore(oldest)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not delete old skins of heads.", ex);
        }
    }

    @Override
    public void close() {
        this.threads.shutdownNow();
        this.download.close();
    }
}
