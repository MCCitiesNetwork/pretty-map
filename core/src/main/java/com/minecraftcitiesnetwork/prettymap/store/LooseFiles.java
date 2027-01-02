package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Files that were packed in a hurry. Once nothing was new in one for a while, it is packed again as small as gzip can be. That takes
 * about a tenth of a second for each, so it goes in short steps, and whatever is more important comes in between. A file
 * that changes meanwhile begins anew.
 *
 * @param <K> what names a file
 */
final class LooseFiles<K> {

    /** A file is packed again when nothing was new in it for so many milliseconds, as others would soon be another one. */
    private static final long QUIET = 30_000;
    /** A change need not wait for longer than this and one step of {@link Squeezer}. */
    private static final long AT_ONCE = TimeUnit.MILLISECONDS.toNanos(5);

    /** What is in them, and where they lie. */
    interface Source<K> {

        /** What is to be in the file, or null when there is nothing to do. Only good until the next file is read or written. */
        @Nullable ByteBuffer open(@NotNull K file) throws IOException;

        /** How many bytes it has now. */
        long size(@NotNull K file) throws IOException;

        void write(@NotNull K file, byte @NotNull [] content) throws IOException;

        /** What to write of the file that was opened last. @param zipped the smallest gzip of it */
        default byte @NotNull [] smallest(@NotNull K file, byte @NotNull [] zipped) {
            return zipped;
        }
    }

    private final Source<K> source;
    /** When each was written. The latest stand last. */
    private final Map<K, Long> since = new LinkedHashMap<>();
    /** The one that is being packed. */
    private @Nullable K current;
    /** Large, so it is here only while there is something to pack. */
    private @Nullable Squeezer squeezer;

    LooseFiles(@NotNull Source<K> source) {
        this.source = source;
    }

    /** Has to follow whenever a file was written in a hurry. */
    void add(@NotNull K file, long now) {
        remove(file);
        this.since.put(file, now);
    }

    /** Has to come before a file changes or goes, as what was made of it so far must not take its place. */
    void remove(@NotNull K file) {
        this.since.remove(file);
        if (file.equals(this.current)) {
            this.current = null;
        }
    }

    /** How many wait for their turn. */
    int count() {
        return this.since.size();
    }

    boolean holds(@NotNull K file) {
        return this.since.containsKey(file);
    }

    void clear() {
        this.since.clear();
        this.current = null;
    }

    /** All that still have to be packed, also the one that is not done yet. */
    @NotNull List<K> all() {
        List<K> all = new ArrayList<>(this.since.keySet());
        if (this.current != null) {
            all.addFirst(this.current);
        }
        return all;
    }

    /** Works for some milliseconds. Returns whether there was anything to do, so that there may be more. */
    boolean goOn(long now) throws IOException {
        if (this.current == null) {
            return start(now);
        }
        K file = this.current;
        // Until this step has worked: a file that cannot be packed must not hold up the others
        this.current = null;
        long until = System.nanoTime() + AT_ONCE;
        boolean hasMore = true;
        while (hasMore && System.nanoTime() - until < 0) {
            hasMore = this.squeezer.goOn();
        }
        if (hasMore) {
            this.current = file;
            return true;
        }
        byte[] zipped = this.source.smallest(file, this.squeezer.finish());
        // Of very few bytes the usual gzip sometimes makes one or two less
        if (zipped.length <= this.source.size(file)) {
            this.source.write(file, zipped);
        }
        return true;
    }

    private boolean start(long now) throws IOException {
        Iterator<Map.Entry<K, Long>> oldest = this.since.entrySet().iterator();
        Map.Entry<K, Long> next = oldest.hasNext() ? oldest.next() : null;
        if (next == null || now - next.getValue() < QUIET) {
            this.squeezer = null;
            return false;
        }
        K file = next.getKey();
        // Before it is read, for the same reason
        oldest.remove();
        ByteBuffer content = this.source.open(file);
        if (content != null) {
            this.squeezer = this.squeezer == null ? new Squeezer() : this.squeezer;
            this.squeezer.start(content.array(), content.limit());
            this.current = file;
        }
        return true;
    }
}
