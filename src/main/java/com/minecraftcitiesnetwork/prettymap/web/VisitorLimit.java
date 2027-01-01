package com.minecraftcitiesnetwork.prettymap.web;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts how often each visitor asks. Behind a web server on the same computer or network all of them come from its
 * address, so the one that it names counts as well. As anybody can write such a name, only {@link Proxies} are believed, and
 * all that comes through one web server has a limit too.
 */
final class VisitorLimit {

    /** All who come through one web server may together ask so many times as often as one visitor. */
    static final int THROUGH_ONE = 30;
    static final int SECONDS = 10;
    /** Those who come when so many are counted already share one count, so nobody can fill the memory. */
    static final int MOST_VISITORS = 10_000;

    private static final Visitor OTHERS = new Visitor(-1, false);

    /** @param address see {@link #numberOf} */
    private record Visitor(long address, boolean isWebServer) {
    }

    private final LongSupplier nanos;
    private final Map<Visitor, Integer> counts = new HashMap<>();
    private long since;

    /** @param nanos the time, as {@link System#nanoTime} tells it */
    VisitorLimit(@NotNull LongSupplier nanos) {
        this.nanos = nanos;
        this.since = nanos.getAsLong();
    }

    /**
     * Counts one question.
     *
     * @param from  who is at the other end of the connection, or null when nobody knows
     * @param named what X-Forwarded-For says, if there is any
     * @param rules how often one visitor may ask, and whom to believe
     * @return 0, or for how many seconds the visitor has to wait
     */
    synchronized int count(@Nullable InetAddress from, @Nullable String named, @NotNull WebRules rules) {
        long passed = this.nanos.getAsLong() - this.since;
        if (passed >= TimeUnit.SECONDS.toNanos(SECONDS)) {
            this.counts.clear();
            this.since += passed;
            passed = 0;
        }
        boolean isAllowed;
        if (rules.proxies().isTrusted(from)) {
            InetAddress visitor = rules.proxies().visitor(from, named);
            // One visitor who asks too often must not use up what the web server has for all
            isAllowed = (Objects.equals(visitor, from) || take(new Visitor(numberOf(visitor), false), rules.questions()))
                    && take(new Visitor(numberOf(from), true), rules.questions() * THROUGH_ONE);
        } else {
            isAllowed = take(new Visitor(numberOf(from), false), rules.questions());
        }
        return isAllowed ? 0 : SECONDS - (int) TimeUnit.NANOSECONDS.toSeconds(passed);
    }

    private boolean take(@NotNull Visitor visitor, int allowed) {
        Visitor counted = this.counts.size() < MOST_VISITORS || this.counts.containsKey(visitor) ? visitor : OTHERS;
        int count = this.counts.getOrDefault(counted, 0);
        if (count >= allowed) {
            return false;
        }
        this.counts.put(counted, count + 1);
        return true;
    }

    /** Of IPv6 only the first half, as everybody has the whole second half to choose from. */
    static long numberOf(@Nullable InetAddress address) {
        if (address == null) {
            return 0;
        }
        ByteBuffer bytes = ByteBuffer.wrap(address.getAddress());
        return address instanceof Inet4Address ? bytes.getInt() & 0xffffffffL : bytes.getLong();
    }
}
