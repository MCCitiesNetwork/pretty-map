package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Finds chunks that go back and forth, such as those with a redstone clock or a door that never rests. They would keep
 * the map busy with something that nobody has built, so they are drawn only now and then.
 */
final class Restless {

    private static final int REMEMBERED = 8;
    /** A chunk that looks as it did before so many times in a row does not rest. Somebody may also undo something. */
    private static final int TIMES = 3;
    private static final long FORGET_AFTER = 60_000;
    private static final long WAIT = 10_000;

    private static final class Looks {

        private final int[] fingerprints = new int[REMEMBERED];
        private int next;
        private int times;
        private long last;
    }

    private final Map<ChunkPlace, Looks> chunks = new HashMap<>();
    private long lastTidy;

    /** Notes how a chunk looks now, and returns how many milliseconds it should wait longer than others. */
    long delay(@NotNull ChunkPlace chunk, int fingerprint, long now) {
        if (now - this.lastTidy > FORGET_AFTER) {
            this.lastTidy = now;
            this.chunks.values().removeIf(looks -> now - looks.last > FORGET_AFTER);
        }
        Looks looks = this.chunks.computeIfAbsent(chunk, key -> new Looks());
        if (now - looks.last > FORGET_AFTER) {
            looks.times = 0;
        }
        looks.last = now;
        for (int known : looks.fingerprints) {
            if (known == fingerprint) {
                return ++looks.times > TIMES ? WAIT : 0;
            }
        }
        looks.times = 0;
        looks.fingerprints[looks.next++ % REMEMBERED] = fingerprint;
        return 0;
    }
}
