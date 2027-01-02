package com.minecraftcitiesnetwork.prettymap.lands;

import java.lang.reflect.Modifier;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LandsNewsTest {

    /** The server refuses to register for any other event, and then the module would not start. */
    @Test
    void eachEventCanBeHeardOf() throws ReflectiveOperationException {
        for (Class<? extends Event> kind : LandsNews.CHANGES) {
            Assertions.assertTrue(Modifier.isStatic(kind.getMethod("getHandlerList").getModifiers()), kind.getName());
            Assertions.assertInstanceOf(HandlerList.class, kind.getMethod("getHandlerList").invoke(null), kind.getName());
        }
    }
}
