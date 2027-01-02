package com.minecraftcitiesnetwork.prettymap.skin;

import java.io.IOException;
import java.net.http.HttpClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks websites, and is made with the first question only. Making one reads all certificates that Java trusts, which takes 50 ms or more: one
 * whole tick for the main thread.
 */
public final class LateClient implements AutoCloseable {

    private final HttpClient.Builder builder;
    private @Nullable HttpClient made;
    private boolean isClosed;

    /** @param builder nobody else may use it */
    public LateClient(@NotNull HttpClient.Builder builder) {
        this.builder = builder;
    }

    /** Not for the main thread. Fails once it is closed. */
    public synchronized @NotNull HttpClient get() throws IOException {
        if (this.isClosed) {
            throw new IOException("Nobody asks websites any more");
        }
        if (this.made == null) {
            this.made = this.builder.build();
        }
        return this.made;
    }

    /** Whether anybody has asked yet. */
    synchronized boolean isMade() {
        return this.made != null;
    }

    @Override
    public synchronized void close() {
        this.isClosed = true;
        if (this.made != null) {
            this.made.shutdownNow();
        }
    }
}
