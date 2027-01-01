package com.minecraftcitiesnetwork.prettymap.web;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.eclipse.jetty.http2.frames.WindowUpdateFrame;
import org.eclipse.jetty.io.EndPoint;
import org.eclipse.jetty.io.RateControl;
import org.jetbrains.annotations.NotNull;

/**
 * Cuts off a connection with HTTP/2 that only keeps the server busy. Jetty itself allows 128 parts of any kind in a second that no browser should
 * need to send. But some say for each file that they take more of it, and count as that when the file is small and complete already.
 * Those cost next to nothing, so here they have a limit of their own. Requests that are taken back at once cost as much as others.
 */
final class Trouble implements RateControl {

    /** A first visit has more files than Jetty allows, and all visitors of a web server in front may share one connection. */
    static final int MOST_LATE = 2000;
    static final int MOST_OTHERS = 128;

    /** Each connection gets its own. */
    static final RateControl.Factory FOR_EACH = new RateControl.Factory() {
        @Override
        public @NotNull RateControl newRateControl(@NotNull EndPoint connection) {
            return new Trouble(System::nanoTime);
        }
    };

    private final LongSupplier nanos;
    private long since;
    private int late;
    private int others;

    /** @param nanos the time, as {@link System#nanoTime} tells it */
    Trouble(@NotNull LongSupplier nanos) {
        this.nanos = nanos;
        this.since = nanos.getAsLong();
    }

    /** Only the thread that reads the connection asks. */
    @Override
    public boolean onEvent(@NotNull Object part) {
        long now = this.nanos.getAsLong();
        if (now - this.since >= TimeUnit.SECONDS.toNanos(1)) {
            this.since = now;
            this.late = 0;
            this.others = 0;
        }
        if (part instanceof WindowUpdateFrame more && more.getWindowDelta() > 0) {
            return ++this.late <= MOST_LATE;
        }
        return ++this.others <= MOST_OTHERS;
    }
}
