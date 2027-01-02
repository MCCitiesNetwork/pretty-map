package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ListingTest {

    @Test
    void namesAreMadeSafeForAnAddress() {
        Assertions.assertEquals("https://example.com/my%20world/a%2Fb%28c%29",
                new Listing("https://example.com/{world}/{plot}").of("my world", "a/b(c)"));
    }

    @Test
    void thereIsNoLinkWithoutAWebsite() {
        Assertions.assertEquals("", new Listing("").of("world", "c-104"));
    }

    @Test
    void noAddressEndsTheLinkItStandsIn() {
        String address = new Listing("https://example.com/[*]?{plot}").of("world", "a*b");
        Assertions.assertEquals("https://example.com/%5B%2A%5D?a%2Ab", address);
        Assertions.assertEquals(address, Marker.plain(address));
    }
}
