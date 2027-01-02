package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The web servers that may say in X-Forwarded-For who a visitor is, as anybody can write such a header: those on this computer
 * and in private networks, and those that the owner names.
 */
public final class Proxies {

    static final Proxies NONE = new Proxies(List.of());

    private static final int LONGEST_ADDRESS = 64;

    private final List<Range> named;

    /** All addresses that begin with the same bits. */
    private record Range(byte @NotNull [] start, int bits) {

        private boolean holds(byte @NotNull [] address) {
            if (address.length != this.start.length) {
                return false;
            }
            int whole = this.bits / Byte.SIZE;
            int rest = this.bits % Byte.SIZE;
            return Arrays.equals(this.start, 0, whole, address, 0, whole)
                    && (rest == 0 || (this.start[whole] ^ address[whole]) >> Byte.SIZE - rest == 0);
        }
    }

    /** @param named addresses, and ranges such as 173.245.48.0/20. What is neither is left out */
    public Proxies(@NotNull List<String> named) {
        this.named = named.stream().map(Proxies::range).filter(Objects::nonNull).toList();
    }

    private static @Nullable Range range(@NotNull String written) {
        String[] both = written.strip().split("/", 2);
        InetAddress start = read(both[0]);
        if (start == null || both.length > 1 && !both[1].matches("\\d{1,3}")) {
            return null;
        }
        int all = start.getAddress().length * Byte.SIZE;
        int bits = both.length > 1 ? Integer.parseInt(both[1]) : all;
        return bits > all ? null : new Range(start.getAddress(), bits);
    }

    /** Whether to believe what comes from there. Nobody knows where null is, but it is no connection from far away. */
    boolean isTrusted(@Nullable InetAddress address) {
        return !Visits.isOutside(address) || this.named.stream().anyMatch(range -> range.holds(address.getAddress()));
    }

    /**
     * Who asks. Each web server adds at the end of the header who came to it, so whatever stands before the first one that is
     * not trusted may be made up.
     *
     * @param from      who is at the other end of the connection
     * @param forwarded all that X-Forwarded-For says, if there is any
     * @return {@code from} when nobody who is trusted says anything else
     */
    @Nullable InetAddress visitor(@Nullable InetAddress from, @Nullable String forwarded) {
        InetAddress visitor = from;
        int end = forwarded == null ? -1 : forwarded.length();
        while (end >= 0 && isTrusted(visitor)) {
            int comma = forwarded.lastIndexOf(',', end - 1);
            InetAddress before = read(forwarded.substring(comma + 1, end));
            if (before == null) {
                return visitor;
            }
            visitor = before;
            end = comma;
        }
        return visitor;
    }

    /** Null when it is no address. Never looks up a name, as that would ask others. */
    private static @Nullable InetAddress read(@NotNull String written) {
        String address = written.strip();
        if (address.startsWith("[")) {
            address = address.replaceFirst("^\\[([^]]*)](?::\\d*)?$", "$1");
        } else if (address.indexOf(':') == address.lastIndexOf(':')) {
            address = address.replaceFirst(":\\d*$", "");
        }
        if (address.isEmpty() || address.length() > LONGEST_ADDRESS || address.indexOf('%') >= 0) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(address);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
