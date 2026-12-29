package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ProxiesTest {

    private final Proxies proxies = new Proxies(List.of("173.245.48.0/20", "2400:cb00::/32", " 203.0.113.9 ", "2a06:98c0::/29",
            "1.2.3.4/33", "example.com", "8.8.8.8/x", "9.9.9.9/", ""));

    private boolean isTrusted(@NotNull String address) {
        return this.proxies.isTrusted(InetAddress.ofLiteral(address));
    }

    private @NotNull String visitor(@NotNull String from, @Nullable String forwarded) {
        return this.proxies.visitor(InetAddress.ofLiteral(from), forwarded).getHostAddress();
    }

    @Test
    void rangesEndWhereTheySay() {
        for (String inside : new String[] {"173.245.48.0", "173.245.63.255", "2400:cb00:ffff::1", "203.0.113.9", "2a06:98c7::1", "127.0.0.1", "10.1.2.3"}) {
            Assertions.assertTrue(isTrusted(inside), inside);
        }
        for (String outside : new String[] {"173.245.47.255", "173.245.64.0", "2400:cb01::1", "203.0.113.8", "2a06:98c8::1", "1.2.3.4", "8.8.8.8", "9.9.9.9"}) {
            Assertions.assertFalse(isTrusted(outside), outside);
        }
        Assertions.assertTrue(new Proxies(List.of("0.0.0.0/0")).isTrusted(InetAddress.ofLiteral("8.8.8.8")));
    }

    @Test
    void theListIsReadFromTheRight() {
        Assertions.assertEquals("198.51.100.1", visitor("127.0.0.1", "6.6.6.6, 198.51.100.1, 173.245.48.1,10.0.0.7"));
        Assertions.assertEquals("198.51.100.1", visitor("173.245.48.1", "198.51.100.1"));
        Assertions.assertEquals("198.51.100.1", visitor("198.51.100.1", "6.6.6.6"), "nobody believes a visitor");
        Assertions.assertEquals("192.168.1.5", visitor("127.0.0.1", "192.168.1.5"));
        Assertions.assertEquals("10.0.0.7", visitor("127.0.0.1", "unknown, 10.0.0.7"));
        for (String nothing : new String[] {null, "", ",", " , ,"}) {
            Assertions.assertEquals("173.245.48.1", visitor("173.245.48.1", nothing));
        }
        Assertions.assertNull(this.proxies.visitor(null, null));
    }
}
