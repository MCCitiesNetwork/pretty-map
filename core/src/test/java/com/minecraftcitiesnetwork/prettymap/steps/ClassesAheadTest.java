package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ClassesAheadTest {

    private static final List<String> READY = new CopyOnWriteArrayList<>();

    private static final class Outer {

        static {
            READY.add("outer");
        }

        private static final class Inner {

            static {
                READY.add("inner");
            }
        }
    }

    @Test
    void getsReadyAlsoWhatIsInside() {
        Class<?> outer = Outer.class;
        Assertions.assertEquals(List.of(), READY, "A test that finds them ready says nothing");
        ClassesAhead.load(outer);
        Assertions.assertEquals(List.of("outer", "inner"), READY);
    }
}
