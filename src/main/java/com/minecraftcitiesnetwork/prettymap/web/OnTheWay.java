package com.minecraftcitiesnetwork.prettymap.web;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Knows how much memory answers need that visitors have not taken yet. Otherwise somebody who asks for thousands of files and reads
 * none of them would fill the memory that the game needs.
 *
 * <p>Each visitor may have as much waiting as is still free. So whoever takes nothing never gets more than half of it, and all others go on.
 */
final class OnTheWay {

    /** What the web server needs for each answer that waits, however short that is: 2 to 3 kB. */
    static final int EACH = 1 << 12;

    private long most;
    private final Load all = new Load();
    /** Only those who wait for something. */
    private final Map<Long, Load> visitors = new HashMap<>();

    /** Answers that wait. A content that is in memory only once counts once, such as markers that many get. */
    private static final class Load {

        private final Map<byte[], Integer> contents = new IdentityHashMap<>(4);
        private long size;

        private void add(byte @NotNull [] content) {
            this.size += EACH + (this.contents.merge(content, 1, Integer::sum) == 1 ? content.length : 0);
        }

        private void remove(byte @NotNull [] content) {
            this.size -= EACH + (this.contents.computeIfPresent(content, (same, count) -> count == 1 ? null : count - 1) == null ? content.length : 0);
        }
    }

    /** @param most how many bytes may wait */
    OnTheWay(long most) {
        this.most = most;
    }

    /** Another limit, for tests. */
    synchronized void allow(long bytes) {
        this.most = bytes;
    }

    /** @param visitor see {@link VisitorLimit#numberOf} */
    synchronized boolean isTooMuchFor(long visitor) {
        Load own = this.visitors.get(visitor);
        return (own == null ? 0 : own.size) >= this.most - this.all.size;
    }

    /** How many bytes wait now. */
    synchronized long size() {
        return this.all.size;
    }

    synchronized void add(long visitor, byte @NotNull [] content) {
        this.all.add(content);
        this.visitors.computeIfAbsent(visitor, number -> new Load()).add(content);
    }

    /** Has to follow once for each {@link #add}. */
    synchronized void remove(long visitor, byte @NotNull [] content) {
        this.all.remove(content);
        Load own = this.visitors.get(visitor);
        own.remove(content);
        if (own.contents.isEmpty()) {
            this.visitors.remove(visitor);
        }
    }
}
