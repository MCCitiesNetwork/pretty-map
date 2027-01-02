package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.SavedMap;
import com.minecraftcitiesnetwork.prettymap.shape.MapColours;
import com.minecraftcitiesnetwork.prettymap.store.MapBook;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows what maps in the item frames of all worlds show, also those that a plugin has painted. The server tells it of some, and all others
 * come from the files of the server, which are looked at again and again as somebody may paint on. Only the thread of {@link MapWorker} may
 * use it, but any may {@link #read}.
 */
public final class MapPictures {

    private static final long LOOK_EVERY = 60_000;
    /** What no frame has any more stays for so long, as pages may still ask for it, and worlds open one after another. */
    private static final long KEPT = 600_000;
    /** A change need not wait for longer than this and one file. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(8);
    /** Each takes 2 to 17 kB, on the disk and in memory. */
    private static final int MOST = 10_000;
    /** Instead of a picture: there is nothing on the map, or no room for one more. */
    private static final long EMPTY = 0;
    private static final long NO_ROOM = 2;

    private final MapBook book;
    private final @Nullable Path files;
    private final int most;
    private final Logger logger;
    private final Map<Integer, MapBook.Seen> maps;
    private final Deque<Integer> open = new ArrayDeque<>();
    /** Maps and pictures that no frame shows any more. */
    private final Map<Integer, Long> unusedMaps = new HashMap<>();
    private final Map<Long, Long> unusedPictures = new HashMap<>();
    private long lastLook = -LOOK_EVERY;
    private int count;
    private int news;
    private boolean hasWarned;

    /**
     * @param folder of the map
     * @param files  where the server keeps its maps, or null when nobody knows
     */
    public MapPictures(@NotNull Path folder, @Nullable Path files, @NotNull Logger logger) throws IOException {
        this(folder, files, MOST, logger);
    }

    MapPictures(@NotNull Path folder, @Nullable Path files, int most, @NotNull Logger logger) throws IOException {
        this.book = new MapBook(folder.resolve("maps.log"));
        this.files = files;
        this.most = most;
        this.logger = logger;
        this.maps = this.book.maps();
        this.count = this.book.pictures().size();
        // Without its picture a map has to be looked at again
        this.maps.values().removeIf(seen -> isPicture(seen.picture()) && !this.book.holds(seen.picture()));
    }

    private static boolean isPicture(long picture) {
        return (picture & 1) != 0;
    }

    /** Is another number once any map shows something else. */
    int news() {
        return this.news;
    }

    /** What a map shows, or 0 for nothing. */
    long pictureOf(int map) {
        MapBook.Seen seen = this.maps.get(map);
        return seen == null || !isPicture(seen.picture()) ? 0 : seen.picture();
    }

    /** Looks at a map that nobody has seen before. */
    void need(int map) {
        if (!this.maps.containsKey(map)) {
            look(map);
        }
    }

    /** The server says what these show right now. */
    void hear(@NotNull Map<Integer, LiveChunks.Painted> told) {
        told.forEach((map, painted) -> set(map, painted.colours(), -painted.at()));
    }

    private void look(int map) {
        if (this.files == null) {
            return;
        }
        Path file = SavedMap.file(this.files, map);
        // Before it is read, so that whatever is saved meanwhile counts as new
        long touched = file.toFile().lastModified();
        MapBook.Seen seen = this.maps.get(map);
        boolean isKnown = seen != null && (seen.at() < 0 ? touched <= -seen.at() : touched == seen.at());
        if (touched == 0 || isKnown && !(seen.picture() == NO_ROOM && this.count < this.most)) {
            return;
        }
        try {
            byte[] colours = SavedMap.colours(file);
            if (colours != null) {
                set(map, colours, touched);
            }
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Will look at map " + map + " again later", ex);
        }
    }

    private void set(int map, byte @NotNull [] colours, long at) {
        long picture = isEmpty(colours) ? EMPTY : this.book.nameOf(colours);
        MapBook.Seen before = this.maps.get(map);
        if (before != null && before.picture() == picture && at < 0) {
            return;
        }
        try {
            if (isPicture(picture) && !this.book.holds(picture)) {
                if (this.count >= this.most) {
                    picture = NO_ROOM;
                    warn();
                } else {
                    this.book.put(picture, colours);
                    this.count++;
                }
            }
            MapBook.Seen seen = new MapBook.Seen(picture, at);
            this.book.note(map, seen);
            this.maps.put(map, seen);
            if (before == null || before.picture() != picture) {
                this.news++;
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not save the picture of a map. Trying again later.", ex);
        }
    }

    private void warn() {
        if (!this.hasWarned) {
            this.hasWarned = true;
            this.logger.warning("The map has reached its limit of " + this.most + " pictures of maps in item frames, so new ones stay empty.");
        }
    }

    private static boolean isEmpty(byte @NotNull [] colours) {
        for (byte colour : colours) {
            if ((colour & 0xff) >= 4) {
                return false;
            }
        }
        return true;
    }

    /**
     * Goes on for a moment. Returns whether there was anything to do.
     *
     * @param inFrames all maps that hang in any world, or null when they are not to be shown
     */
    boolean goOn(long now, @Nullable Collection<Integer> inFrames) {
        if (inFrames == null) {
            return clear();
        }
        if (this.open.isEmpty()) {
            if (now - this.lastLook < LOOK_EVERY) {
                return false;
            }
            this.lastLook = now;
            Set<Integer> used = new HashSet<>(inFrames);
            tidy(now, used);
            this.open.addAll(used);
        }
        long until = System.nanoTime() + AT_ONCE;
        while (!this.open.isEmpty() && System.nanoTime() - until < 0) {
            look(this.open.poll());
        }
        return true;
    }

    /** Whether the next {@link #goOn} looks at all that hangs in frames. */
    boolean isDue(long now) {
        return this.open.isEmpty() && now - this.lastLook >= LOOK_EVERY;
    }

    private boolean clear() {
        this.open.clear();
        this.maps.clear();
        this.unusedMaps.clear();
        this.unusedPictures.clear();
        this.count = 0;
        this.lastLook = -LOOK_EVERY;
        try {
            return this.book.clear();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Will forget what maps show later", ex);
            return false;
        }
    }

    private void tidy(long now, @NotNull Set<Integer> used) {
        List<Integer> maps = old(now, this.maps.keySet(), used, this.unusedMaps);
        Set<Long> shown = new HashSet<>();
        this.maps.forEach((map, seen) -> {
            if (used.contains(map)) {
                shown.add(seen.picture());
            }
        });
        List<Long> pictures = old(now, this.book.pictures(), shown, this.unusedPictures);
        try {
            this.book.remove(maps, pictures);
            maps.forEach(this.maps::remove);
            this.count -= pictures.size();
        } catch (IOException ex) {
            this.logger.log(Level.FINE, "Will take away what no map shows any more later", ex);
        }
    }

    /** Those that nobody has used for a while. */
    private static <T> @NotNull List<T> old(long now, @NotNull Set<T> all, @NotNull Set<T> used, @NotNull Map<T, Long> since) {
        since.keySet().removeIf(one -> used.contains(one) || !all.contains(one));
        all.stream().filter(one -> !used.contains(one)).forEach(one -> since.putIfAbsent(one, now));
        return since.entrySet().stream().filter(one -> now - one.getValue() >= KEPT).map(Map.Entry::getKey).toList();
    }

    /** The colours that maps can have, and then for each of these pictures the number of the colour of each dot. Null when one of them is not here. */
    public @Nullable MapFile read(@NotNull Collection<Long> pictures) throws IOException {
        byte[] all = new byte[MapColours.BYTES + pictures.size() * SavedMap.DOTS];
        System.arraycopy(MapColours.all(), 0, all, 0, MapColours.BYTES);
        int to = MapColours.BYTES;
        for (long picture : pictures) {
            byte[] colours = this.book.colours(picture);
            if (colours == null) {
                return null;
            }
            System.arraycopy(colours, 0, all, to, colours.length);
            to += colours.length;
        }
        return new MapFile(Pack.zip(all), true);
    }
}
