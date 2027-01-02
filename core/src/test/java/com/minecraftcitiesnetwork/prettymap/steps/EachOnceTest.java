package com.minecraftcitiesnetwork.prettymap.steps;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EachOnceTest {

    /** By their names, in that order. */
    private final Map<String, String> towns = new ConcurrentSkipListMap<>(Map.of("b", "first", "c", "second", "d", "third"));
    private final EachOnce<String> each = new EachOnce<>(this.towns::values);

    private Set<String> rest() {
        Set<String> found = new HashSet<>();
        for (String next = this.each.next(); next != null; next = this.each.next()) {
            Assertions.assertTrue(found.add(next), "Twice: " + next);
        }
        return found;
    }

    @Test
    void findsAll() {
        Assertions.assertEquals(Set.of("first", "second", "third"), rest());
        Assertions.assertNull(this.each.next());
    }

    @Test
    void findsOneThatGetsAnotherNameMeanwhile() {
        Assertions.assertEquals("first", this.each.next());
        this.towns.put("a", this.towns.remove("d"));
        Assertions.assertEquals(Set.of("second", "third"), rest(), "It stands before the others now");
    }

    @Test
    void tellsOfNoneTwice() {
        Assertions.assertEquals("first", this.each.next());
        this.towns.put("e", this.towns.remove("b"));
        Assertions.assertEquals(Set.of("second", "third"), rest());
    }
}
