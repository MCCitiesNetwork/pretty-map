package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class VisitsTest {

    private static @NotNull String after(@NotNull String from, @Nullable String forwarded) {
        Visits visits = new Visits();
        visits.add(InetAddress.ofLiteral(from), forwarded, Proxies.NONE);
        return visits.describe();
    }

    @Test
    void anAddressOfTheInternetCountsAsOutside() {
        Assertions.assertTrue(new Visits().describe().startsWith("Nobody"));
        for (String outside : new String[] {"8.8.8.8", "100.1.2.3", "2606:4700::1"}) {
            Assertions.assertEquals("It was opened from outside your network.", after(outside, null), outside);
            Assertions.assertEquals("It was opened from outside your network.", after("127.0.0.1", outside + ", 10.0.0.1"), outside);
        }
    }

    @Test
    void privateNetworksDoNot() {
        for (String inside : new String[] {"127.0.0.1", "10.0.0.162", "192.168.1.4", "172.17.0.1", "100.64.0.9", "::1", "fd00::7", "fe80::1"}) {
            Assertions.assertTrue(after(inside, null).startsWith("Nobody outside"), inside);
        }
        Assertions.assertTrue(after("127.0.0.1", "nobody knows").startsWith("Nobody outside"));
    }
}
