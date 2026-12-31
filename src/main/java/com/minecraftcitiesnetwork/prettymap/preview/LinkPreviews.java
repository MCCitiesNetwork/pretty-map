package com.minecraftcitiesnetwork.prettymap.preview;

import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What chats show below a link to the map: a picture of the place, drawn when they ask for it. It is never on the disk, and
 * stays in memory for a minute, as a chat with many readers may ask more than once.
 *
 * <p>The game comes first: one thread that gives way to all others draws, rests after each picture, and does nothing while the
 * server is busy. A chat then shows the link without a picture.
 */
public final class LinkPreviews implements AutoCloseable {

    /** Nobody looks from farther away. */
    private static final double FARTHEST = 30_000;
    /** The lens takes in so many blocks from top to bottom for each block of distance. */
    private static final double SEEN = 2 * Math.tan(.42);
    /** Those of free flight have parts of blocks, and one number more. */
    private static final Pattern PLACE = Pattern.compile("(?:([a-z0-9_][a-z0-9_.-]{0,130})(?:/|$))?"
            + "(?:(-?\\d{1,8}(?:\\.\\d{1,2})?),(-?\\d{1,8}(?:\\.\\d{1,2})?),(\\d{1,6}(?:\\.\\d{1,2})?)(?:,-?\\d{1,9}(?:\\.\\d{1,2})?){0,3})?");
    /** So many pictures are drawn in a minute, whoever asks, and so many wait for their turn. */
    private static final int MOST_IN_A_MINUTE = 20;
    private static final int MOST_WAITING = 4;
    private static final int KEPT = 12;
    private static final long REST = TimeUnit.SECONDS.toMillis(1);
    /** The thread ends when nobody asks for so many seconds. */
    private static final int IDLE = 10;
    private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);

    /**
     * A world as previews need it.
     *
     * @param home    x and z of what it shows at first, and how many blocks fit from top to bottom
     * @param colours what the owner has chosen
     */
    public record World(@NotNull String id, @NotNull String title, @NotNull WorldKind kind, int @NotNull [] home, @NotNull Colours colours,
                        @NotNull Files files) {
    }

    /** Colours as {@code #rrggbb}, or null for the usual ones: of the sky around the land, and of the pin. */
    public record Colours(@Nullable String sky, @Nullable String pin) {

        public static final Colours USUAL = new Colours(null, null);
    }

    /** Where the files of a world come from. */
    @FunctionalInterface
    public interface Files {

        /** Null when there is no such file. */
        @Nullable MapFile read(int level, int x, int z) throws IOException;
    }

    /**
     * What a link shows.
     *
     * @param isHome whether the link names no place, so that there is no need to tell the coordinates
     */
    public record Place(@NotNull World world, int x, int z, double blocksHigh, boolean isHome) {
    }

    /** Too many ask at once, or the server has enough to do. */
    public static final class BusyException extends Exception {

        private static final long serialVersionUID = 1;
    }

    /** @param type png or jpeg */
    public record Preview(byte @NotNull [] content, @NotNull String type) {
    }

    private record Key(@NotNull String world, int x, int z, @NotNull PlacePicture.Scale scale) {
    }

    /** One picture, and the rest after it. */
    private record Drawing(@NotNull FutureTask<Preview> task, long rest) implements Runnable {

        @Override
        public void run() {
            this.task.run();
            if (this.task.state() == Future.State.FAILED && this.task.exceptionNow() instanceof BusyException) {
                // Nothing was drawn
                return;
            }
            try {
                Thread.sleep(this.rest);
            } catch (InterruptedException ex) {
                // The map is being closed
                Thread.currentThread().interrupt();
            }
        }
    }

    private final Function<String, World> worlds;
    private final BooleanSupplier isOn;
    private final BooleanSupplier isServerBusy;
    private final LongSupplier clock;
    private final long rest;
    private final Executor afterAMinute;
    private final Map<Key, Preview> kept = new LinkedHashMap<>();
    /** Pictures that are being drawn or wait for it. Whoever asks for the same one waits for it as well. */
    private final Map<Key, FutureTask<Preview>> open = new HashMap<>();
    private final long[] drawnAt = new long[MOST_IN_A_MINUTE];
    private int drawn;
    private final ThreadPoolExecutor painter = new ThreadPoolExecutor(1, 1, IDLE, TimeUnit.SECONDS, new ArrayBlockingQueue<>(MOST_WAITING),
            Thread.ofPlatform().name("PrettyMap previews").priority(Thread.MIN_PRIORITY).daemon().factory());

    /** @param worlds finds a world by its name, and the first one without a name. Null: there is none */
    public LinkPreviews(@NotNull Function<String, World> worlds, @NotNull BooleanSupplier isOn, @NotNull BooleanSupplier isServerBusy) {
        this(worlds, isOn, isServerBusy, System::nanoTime, CompletableFuture.delayedExecutor(1, TimeUnit.MINUTES), REST);
    }

    /** @param rest for so many milliseconds after each picture */
    LinkPreviews(@NotNull Function<String, World> worlds, @NotNull BooleanSupplier isOn, @NotNull BooleanSupplier isServerBusy,
                 @NotNull LongSupplier clock, @NotNull Executor afterAMinute, long rest) {
        this.worlds = worlds;
        this.isOn = isOn;
        this.isServerBusy = isServerBusy;
        this.rest = rest;
        this.painter.allowCoreThreadTimeOut(true);
        this.clock = clock;
        this.afterAMinute = afterAMinute;
        Arrays.fill(this.drawnAt, clock.getAsLong() - MINUTE);
    }

    /** The place that an address names, as readAddress in worlds.js reads it. Null when it names none, or previews are off. */
    public @Nullable Place find(@NotNull String address) {
        Matcher named = PLACE.matcher(address);
        if (!this.isOn.getAsBoolean() || !named.matches()) {
            return null;
        }
        World world = this.worlds.apply(named.group(1) == null ? "" : named.group(1));
        if (world == null) {
            return null;
        }
        if (named.group(2) == null) {
            return new Place(world, world.home[0], world.home[1], world.home[2], true);
        }
        double distance = Math.clamp(Double.parseDouble(named.group(4)), 1, FARTHEST);
        return new Place(world, blockOf(named.group(2)), blockOf(named.group(3)), distance * SEEN, false);
    }

    private static int blockOf(@NotNull String number) {
        return (int) Math.floor(Double.parseDouble(number));
    }

    /** The picture of a place. Whoever asks waits until it is drawn. */
    public @NotNull Preview draw(@NotNull Place place) throws IOException, BusyException {
        Key key = new Key(place.world.id, place.x, place.z, PlacePicture.Scale.of(place.blocksHigh));
        FutureTask<Preview> task;
        synchronized (this) {
            Preview before = this.kept.get(key);
            if (before != null) {
                return before;
            }
            task = this.open.get(key);
            if (task == null) {
                task = begin(key, place.world);
            }
        }
        try {
            return task.get();
        } catch (CancellationException ex) {
            throw new BusyException();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusyException();
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof BusyException busy) {
                throw busy;
            }
            throw new IOException("Could not draw a preview", ex.getCause());
        }
    }

    /** Only with the lock. */
    private @NotNull FutureTask<Preview> begin(@NotNull Key key, @NotNull World world) throws BusyException {
        if (this.isServerBusy.getAsBoolean()) {
            throw new BusyException();
        }
        FutureTask<Preview> task = new FutureTask<>(() -> {
            try {
                return drawNext(key, world);
            } finally {
                // Kept by now, so nobody in between begins it again
                end(key);
            }
        });
        try {
            this.painter.execute(new Drawing(task, this.rest));
        } catch (RejectedExecutionException ex) {
            throw new BusyException();
        }
        this.open.put(key, task);
        return task;
    }

    private synchronized void end(@NotNull Key key) {
        this.open.remove(key);
    }

    /** Only on the thread of previews. */
    private @NotNull Preview drawNext(@NotNull Key key, @NotNull World world) throws IOException, BusyException {
        long now = this.clock.getAsLong();
        // It may have become busy while this one waited
        if (this.isServerBusy.getAsBoolean() || now - this.drawnAt[this.drawn % MOST_IN_A_MINUTE] < MINUTE) {
            throw new BusyException();
        }
        this.drawnAt[this.drawn++ % MOST_IN_A_MINUTE] = now;
        char[] dots = PlacePicture.draw(world.files::read, world.kind, world.colours, key.x, key.z, key.scale);
        Preview preview = key.scale.isOfSquares() ? new Preview(PictureFile.png(dots, PlacePicture.WIDTH), "png")
                : new Preview(PictureFile.jpeg(dots, PlacePicture.WIDTH), "jpeg");
        keep(key, preview);
        this.afterAMinute.execute(() -> forget(key, preview));
        return preview;
    }

    private synchronized void keep(@NotNull Key key, @NotNull Preview preview) {
        if (this.kept.size() >= KEPT) {
            this.kept.remove(this.kept.keySet().iterator().next());
        }
        this.kept.put(key, preview);
    }

    private synchronized void forget(@NotNull Key key, @NotNull Preview preview) {
        this.kept.remove(key, preview);
    }

    /** Whoever still waits gets nothing. */
    @Override
    public void close() {
        this.painter.shutdownNow().forEach(waiting -> ((Drawing) waiting).task.cancel(false));
    }

    /**
     * What index.html tells chats about a place.
     *
     * @param title   the name of the map
     * @param address the page, from outside, with a slash at its end
     * @param asked   what the link says after at=
     * @param open    what stands below the name of the whole map
     */
    public static @NotNull String tags(@NotNull Place place, @NotNull String title, @NotNull String address, @NotNull String asked,
                                       @NotNull String open) {
        String name = place.world.title.equals(title) ? title : title + ": " + place.world.title;
        String text = place.isHome ? open : "X " + place.x + "  Z " + place.z;
        return tag("og:type", "website") + tag("og:title", name) + tag("og:description", text)
                + tag("og:image", address + "preview?at=" + asked) + tag("og:image:width", "" + PlacePicture.WIDTH)
                + tag("og:image:height", "" + PlacePicture.HEIGHT)
                + "<meta name=\"twitter:card\" content=\"summary_large_image\">\n";
    }

    private static @NotNull String tag(@NotNull String name, @NotNull String content) {
        return "<meta property=\"" + name + "\" content=\"" + content.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;") + "\">\n";
    }
}
