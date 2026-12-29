package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class VisitorLimitTest {

    private static final int ALLOWED = 100;

    private long now = Long.MAX_VALUE - 5;
    private final VisitorLimit limit = new VisitorLimit(() -> this.now);

    private WebRules rules = WebRules.USUAL;

    private int ask(@NotNull String from, @Nullable String named) {
        return this.limit.count(InetAddress.ofLiteral(from), named, this.rules);
    }

    private void use(int times, @NotNull String from, @Nullable String named) {
        for (int i = 0; i < times; i++) {
            Assertions.assertEquals(0, ask(from, named), from + " " + named + " " + i);
        }
    }

    @Test
    void whoAsksTooOftenWaitsAndOthersDoNot() {
        use(ALLOWED, "203.0.113.1", null);
        this.now += TimeUnit.SECONDS.toNanos(4);
        Assertions.assertEquals(6, ask("203.0.113.1", null));
        Assertions.assertEquals(0, ask("203.0.113.2", null));
        this.now += TimeUnit.SECONDS.toNanos(6);
        Assertions.assertEquals(0, ask("203.0.113.1", null));
    }

    @Test
    void aNameFromFarAwayIsNotBelieved() {
        for (int i = 0; i < ALLOWED; i++) {
            Assertions.assertEquals(0, ask("203.0.113.1", "198.51.100." + i));
        }
        Assertions.assertTrue(ask("203.0.113.1", "198.51.100.200") > 0);
    }

    @Test
    void behindAWebServerEverybodyHasTheirOwn() {
        use(ALLOWED, "127.0.0.1", "198.51.100.1");
        Assertions.assertTrue(ask("127.0.0.1", "198.51.100.1") > 0);
        // What the visitor wrote stands first, and what the web server added last
        Assertions.assertTrue(ask("127.0.0.1", "198.51.100.77, 198.51.100.1") > 0);
        Assertions.assertTrue(ask("127.0.0.1", "198.51.100.1:5000") > 0);
        use(ALLOWED, "10.0.0.4", "198.51.100.2");
        use(ALLOWED, "fd00::4", "198.51.100.3");
        use(ALLOWED, "100.101.102.103", "198.51.100.4");
    }

    @Test
    void madeUpNamesDoNotGetPastTheLimitOfTheWebServer() {
        for (int i = 0; i < ALLOWED * VisitorLimit.THROUGH_ONE; i++) {
            Assertions.assertEquals(0, ask("127.0.0.1", "198.51." + i / 250 + "." + i % 250));
        }
        Assertions.assertTrue(ask("127.0.0.1", "198.51.200.1") > 0);
    }

    @Test
    void whatIsNoAddressIsLeftOut() {
        for (String odd : new String[] {"", ",", "localhost", "example.com", "[", "[]", "::1%lo0", "1.2.3.4.5", "a".repeat(9000),
                "\u0000", "unknown", "[::1", "-1"}) {
            Assertions.assertEquals(0, ask("127.0.0.1", odd), odd);
        }
        Assertions.assertEquals(0, this.limit.count(null, null, this.rules));
    }

    @Test
    void aWholeNetworkOfIpv6IsOneVisitor() {
        for (int i = 0; i < ALLOWED; i++) {
            Assertions.assertEquals(0, ask("2001:db8:1:2::" + Integer.toHexString(i), null));
        }
        Assertions.assertTrue(ask("2001:db8:1:2:ffff::1", null) > 0);
        Assertions.assertEquals(0, ask("2001:db8:1:3::1", null));
        use(ALLOWED - 1, "127.0.0.1", "[2001:db8:1:3::2]:443");
        Assertions.assertTrue(ask("127.0.0.1", "2001:db8:1:3::3") > 0);
    }

    @Test
    void manyVisitorsDoNotFillTheMemory() {
        for (int i = 0; i < VisitorLimit.MOST_VISITORS; i++) {
            Assertions.assertEquals(0, ask("203." + (i >> 16) + "." + (i >> 8 & 255) + "." + (i & 255), null));
        }
        for (int i = 0; i < ALLOWED; i++) {
            Assertions.assertEquals(0, ask("204.0.0." + i, null));
        }
        Assertions.assertTrue(ask("204.0.1.1", null) > 0, "those who come later share one count");
        Assertions.assertEquals(0, ask("203.0.0.1", null), "who was there keeps their own");
    }

    @Test
    void theOwnerSaysHowOften() {
        this.rules = new WebRules(true, "", 1, 10, Set.of(), Proxies.NONE);
        use(10, "203.0.113.1", null);
        Assertions.assertTrue(ask("203.0.113.1", null) > 0);
        for (int i = 0; i < 300; i++) {
            Assertions.assertEquals(0, ask("127.0.0.1", "198.51.100." + i % 100));
        }
        Assertions.assertTrue(ask("127.0.0.1", "198.51.100.200") > 0);
    }

    @Test
    void behindANamedWebServerEverybodyHasTheirOwn() {
        this.rules = new WebRules(true, "", 1, 10, Set.of(), new Proxies(List.of("173.245.48.0/20")));
        use(10, "173.245.48.7", "198.51.100.1");
        Assertions.assertTrue(ask("173.245.48.7", "198.51.100.1") > 0);
        use(10, "173.245.63.255", "198.51.100.2");
        // Two in a row
        use(10, "127.0.0.1", "1.1.1.1, 198.51.100.3, 173.245.50.1");
        Assertions.assertTrue(ask("127.0.0.1", "2.2.2.2, 198.51.100.3, 173.245.50.1") > 0, "what stands before may be made up");
    }
}
