package com.minecraftcitiesnetwork.prettymap.nexo;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ChangesTest {

    private static @NotNull Changes<String> changes(@NotNull List<String> before, @NotNull List<String> now) {
        Changes<String> changes = new Changes<>(before);
        now.forEach(changes::add);
        return changes;
    }

    @Test
    void theAnswerIsThatOfTheWholeLists() {
        List<List<String>> all = List.of(List.of(), List.of("a"), List.of("b"), List.of("a", "b"), List.of("b", "a"), List.of("a", "b", "c"));
        for (List<String> before : all) {
            for (List<String> now : all) {
                Assertions.assertEquals(now.equals(before), changes(before, now).isSameAs(before), before + " and " + now);
                Assertions.assertEquals(now, changes(before, now).all());
            }
        }
    }

    @Test
    void whatCameMeanwhileIsComparedAsWell() {
        Changes<String> changes = changes(List.of("a"), List.of("b"));
        Assertions.assertTrue(changes.isSameAs(List.of("b")));
        Assertions.assertFalse(changes.isSameAs(List.of("a")));
    }
}
