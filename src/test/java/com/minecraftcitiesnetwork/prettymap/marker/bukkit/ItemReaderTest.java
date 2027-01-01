package com.minecraftcitiesnetwork.prettymap.marker.bukkit;

import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ItemReaderTest {

    private static final UUID STEVE = new UUID(0, 1);
    private static final UUID ZOE = new UUID(0, 2);

    @Test
    void aHeadThatMayBeThatOfAHiddenPlayerIsNone() {
        Assertions.assertTrue(ItemReader.mayBe(STEVE, STEVE, "Steve"));
        Assertions.assertTrue(ItemReader.mayBe(STEVE, null, "Steve"), "nobody can tell whose name that is");
        Assertions.assertFalse(ItemReader.mayBe(STEVE, ZOE, "Zoe"));
        Assertions.assertFalse(ItemReader.mayBe(STEVE, null, null), "one that only has a skin, such as from a website of heads");
    }
}
