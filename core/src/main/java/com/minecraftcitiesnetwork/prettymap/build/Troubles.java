package com.minecraftcitiesnetwork.prettymap.build;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** Writes down what nobody expected to go wrong. What goes wrong many times a second is in the log once an hour. */
final class Troubles {

    private static final long SAY_AGAIN_AFTER = 3_600_000;
    private static final long RECENT = 60_000;

    private final Logger logger;
    /** When each kind of trouble was last in the log. */
    private final Map<String, Long> said = new HashMap<>();
    private volatile long recentUntil;

    Troubles(@NotNull Logger logger) {
        this.logger = logger;
    }

    /** @param what did not work, as a sentence. Has to be the same each time */
    void note(@NotNull String what, @NotNull RuntimeException ex, long now) {
        this.recentUntil = now + RECENT;
        // Without the message of the exception, which may name another chunk each time
        String kind = what + ex.getClass().getName();
        Long before = this.said.get(kind);
        boolean isNew = before == null || now - before >= SAY_AGAIN_AFTER;
        if (isNew) {
            this.said.put(kind, now);
        }
        this.logger.log(isNew ? Level.SEVERE : Level.FINE, what + " Trying again.", ex);
    }

    /** Whether anything went wrong in the last minute. Any thread may ask. */
    boolean isRecent(long now) {
        return now < this.recentUntil;
    }
}
