package com.minecraftcitiesnetwork.prettymap.memory;

import java.util.Set;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ServerMapsTest {

    /** Built like the server from inside. */
    public static class Server {

        public final Cache mapDataCache = new Cache();
    }

    private static final class Cache {

        private final Table loaded = new Table();
    }

    public static class Table {

        public boolean containsKey(int map) {
            return Set.of(3, 7).contains(map);
        }
    }

    @Test
    void asksOnlyForMapsThatTheServerHasInMemory() {
        IntPredicate inMemory = ServerMaps.inMemory(new Server());
        Assertions.assertTrue(inMemory.test(3) && inMemory.test(7));
        Assertions.assertFalse(inMemory.test(4), "The server would read its file in the middle of a tick");
    }

    @Test
    void asksForAllWhereTheServerKeepsThem() {
        Assertions.assertTrue(ServerMaps.inMemory(new Object()).test(4));
    }
}
