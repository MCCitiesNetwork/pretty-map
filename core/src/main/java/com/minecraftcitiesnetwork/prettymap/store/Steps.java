package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Remembers what made the last versions of some files into the next ones. Only in memory: whoever asks for more than
 * there is gets the whole file. Any thread may use it.
 *
 * @param <K> what files are called
 */
final class Steps<K> {

    /** No whole file starts like this. */
    private static final byte[] MARK = "LM-STEPS".getBytes(StandardCharsets.US_ASCII);
    /** Together, the steps of all files take no more than this. */
    private static final int MOST_BYTES = 4 << 20;
    /** More steps than this share of the whole file are not worth it, as they do not pack as well. */
    private static final int WORTH = 4;

    private record Step(long from, long to, int length, int sum, byte @NotNull [] difference) {
    }

    private record Asked(@NotNull Object key, long from, long to) {
    }

    /** Those that changed last stand last. */
    private final Map<K, List<Step>> files = new LinkedHashMap<>(16, .75f, true);
    private int bytes;
    /** Large, so it is here only from the first step until {@link #relax}. */
    private @Nullable Difference difference;
    /** Many pages ask for the same at the same time. */
    private Asked lastAsked;
    private byte[] lastAnswer;

    /** Notes that a file went from one version to another. Both contents end at their limit. Only one thread at a time may do so. */
    void add(@NotNull K key, long from, long to, @NotNull ByteBuffer old, @NotNull ByteBuffer now) {
        CRC32 sum = new CRC32();
        sum.update(now.array(), 0, now.limit());
        if (this.difference == null) {
            this.difference = new Difference();
        }
        byte[] difference = this.difference.between(old, now);
        synchronized (this) {
            List<Step> steps = this.files.computeIfAbsent(key, name -> new ArrayList<>());
            if (!steps.isEmpty() && steps.getLast().to != from) {
                forget(steps);
            }
            steps.add(new Step(from, to, now.limit(), (int) sum.getValue(), difference));
            this.bytes += difference.length;
            while (!steps.isEmpty() && steps.stream().mapToInt(step -> step.difference.length).sum() > now.limit() / WORTH) {
                this.bytes -= steps.removeFirst().difference.length;
            }
            Iterator<List<Step>> oldest = this.files.values().iterator();
            while (this.bytes > MOST_BYTES && oldest.hasNext()) {
                forget(oldest.next());
                oldest.remove();
            }
        }
    }

    /** Whether somebody with an older version can get this one, and would need the next step as well. */
    synchronized boolean leadTo(@NotNull K key, long version) {
        List<Step> steps = this.files.get(key);
        return steps != null && !steps.isEmpty() && steps.getLast().to == version;
    }

    /** Gives back the memory that only {@link #add} needs. From the same thread as that. */
    void relax() {
        this.difference = null;
    }

    private void forget(@NotNull List<Step> steps) {
        this.bytes -= steps.stream().mapToInt(step -> step.difference.length).sum();
        steps.clear();
    }

    /** Everything that leads from one version to another, packed, or null when that is not known any more. */
    synchronized byte @Nullable [] between(@NotNull K key, long from, long to) throws IOException {
        Asked asked = new Asked(key, from, to);
        if (asked.equals(this.lastAsked)) {
            return this.lastAnswer;
        }
        List<Step> way = new ArrayList<>();
        long at = from;
        for (Step step : this.files.getOrDefault(key, List.of())) {
            if (step.from == at && at != to) {
                way.add(step);
                at = step.to;
            }
        }
        if (at != to || way.isEmpty()) {
            return null;
        }
        ByteBuffer out = ByteBuffer.allocate(12 + way.stream().mapToInt(step -> 12 + step.difference.length).sum())
                .order(ByteOrder.LITTLE_ENDIAN).put(MARK).putInt(way.size());
        for (Step step : way) {
            out.putInt(step.length).putInt(step.sum).putInt(step.difference.length).put(step.difference);
        }
        this.lastAsked = asked;
        this.lastAnswer = Pack.zip(out.array());
        return this.lastAnswer;
    }
}
