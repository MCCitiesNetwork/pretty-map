package com.minecraftcitiesnetwork.prettymap.web;

import java.net.InetAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class VisitsTest {

    private static boolean after(@NotNull String from, @Nullable String forwarded) {
        Visits visits = new Visits();
        visits.add(InetAddress.ofLiteral(from), forwarded, Proxies.NONE);
        return visits.fromOutside();
    }

    @Test
    void anAddressOfTheInternetCountsAsOutside() {
        Assertions.assertFalse(new Visits().fromOutside());
        for (String outside : new String[] {"8.8.8.8", "100.1.2.3", "2606:4700::1"}) {
            Assertions.assertTrue(after(outside, null), outside);
            Assertions.assertTrue(after("127.0.0.1", outside + ", 10.0.0.1"), outside);
        }
    }

    @Test
    void privateNetworksDoNot() {
        for (String inside : new String[] {"127.0.0.1", "10.0.0.162", "192.168.1.4", "172.17.0.1", "100.64.0.9", "::1", "fd00::7", "fe80::1"}) {
            Assertions.assertFalse(after(inside, null), inside);
        }
        Assertions.assertFalse(after("127.0.0.1", "nobody knows"));
    }
}
