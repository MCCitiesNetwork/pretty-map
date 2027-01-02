package com.minecraftcitiesnetwork.prettymap.build;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MapWorldTest {

    @Test
    void namesAreSafeForFoldersAndAddresses() {
        Assertions.assertEquals("the_nether", MapWorld.idOf("minecraft", "the_nether"));
        Assertions.assertEquals("games.arena.red", MapWorld.idOf("games", "arena/red"));
        Assertions.assertEquals("_...evil", MapWorld.idOf("minecraft", "../evil"));
    }
}
