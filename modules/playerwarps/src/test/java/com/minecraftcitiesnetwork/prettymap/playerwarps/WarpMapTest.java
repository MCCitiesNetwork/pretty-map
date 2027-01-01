package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.steps.ToRead;
import com.olziedev.playerwarps.api.events.update.PlayerWarpUpdateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpCreateEvent;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.event.Event;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WarpMapTest {

    /** Events ask which thread they are made on. */
    @BeforeAll
    static void start() throws ReflectiveOperationException {
        Field server = Bukkit.class.getDeclaredField("server");
        server.setAccessible(true);
        server.set(null, StandIn.of(Server.class, Map.of("isPrimaryThread", true)));
    }

    /** PlayerWarps tells of it before it is in its database, which gives the number. */
    @Test
    void aNewWarpIsSoughtAmongAllAsItMayHaveNoNumberYet() {
        assertReadsAllTwice(new PlayerWarpCreateEvent(null, null));
    }

    @Test
    void anEventWithoutAWarpCountsForAllOfThem() {
        assertReadsAllTwice(new PlayerWarpUpdateEvent(null, null));
    }

    private static void assertReadsAllTwice(Event event) {
        ToRead<Long> toRead = new ToRead<>(2, 20);
        toRead.next(true, 1000);
        WarpMap.hear(event, toRead);
        Assertions.assertNull(Objects.requireNonNull(toRead.next(true, 1000)).asked());
        Assertions.assertNull(Objects.requireNonNull(toRead.next(true, 1000)).asked());
        Assertions.assertNull(toRead.next(true, 1000));
    }
}
