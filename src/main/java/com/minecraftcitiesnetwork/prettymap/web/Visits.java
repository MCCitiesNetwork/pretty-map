package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Whether anybody from outside could open the page since the start. It keeps no addresses. */
public final class Visits {

    private volatile boolean fromOutside;

    /**
     * Somebody opened the page.
     *
     * @param from      the other end of the connection
     * @param forwarded what web servers in front say who it was, or null
     */
    void add(@Nullable InetAddress from, @Nullable String forwarded, @NotNull Proxies proxies) {
        if (isOutside(proxies.visitor(from, forwarded))) {
            this.fromOutside = true;
        }
    }

    /** Then the port is open, which an owner cannot see from inside. */
    public boolean fromOutside() {
        return this.fromOutside;
    }

    /** Whether it is neither on this computer nor in its own network. */
    static boolean isOutside(@Nullable InetAddress address) {
        if (address == null || address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || address.isAnyLocalAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        // Private networks that Java does not know as such: fc00::/7 and 100.64.0.0/10
        return bytes.length == 4 ? bytes[0] != 100 || (bytes[1] & 0xC0) != 64 : (bytes[0] & 0xFE) != 0xFC;
    }
}
