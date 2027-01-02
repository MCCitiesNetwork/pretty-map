package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ShownFilterTest {

    private static final List<String> NETHER = List.of("World_nether", "minecraft:the_nether");
    private static final List<String> WORLD = List.of("world", "minecraft:overworld");

    private static boolean shows(ShownFilter filter, List<String> world, String owner) {
        return filter.shows(world, List.of(owner), List.of("warp:shop"));
    }

    @Test
    void emptyListsShowAll() {
        ShownFilter all = ShownFilter.of(List.of(" "), List.of());
        Assertions.assertTrue(all.showsAll() && all.mayShow(WORLD) && shows(all, WORLD, "Steve"));
    }

    @Test
    void eachKindOfEntryCounts() {
        for (String entry : List.of("steve", "warp:SHOP", "world:world", "world:minecraft:overworld", "World/Steve",
                "minecraft:overworld/Steve")) {
            Assertions.assertTrue(shows(ShownFilter.of(List.of(entry), List.of()), WORLD, "Steve"), entry);
            Assertions.assertFalse(shows(ShownFilter.of(List.of(), List.of(entry)), WORLD, "Steve"), entry);
            Assertions.assertFalse(shows(ShownFilter.of(List.of(entry), List.of(entry)), WORLD, "Steve"), entry);
        }
        Assertions.assertFalse(shows(ShownFilter.of(List.of("world/Steve"), List.of()), NETHER, "Steve"));
        Assertions.assertFalse(shows(ShownFilter.of(List.of("world/Steve"), List.of()), WORLD, "Alex"));
    }

    @Test
    void aWorldIsLeftOutOnlyWhenNothingOfItCanShow() {
        Assertions.assertFalse(ShownFilter.of(List.of(), List.of("world:world_nether")).mayShow(NETHER));
        Assertions.assertFalse(ShownFilter.of(List.of("world:world"), List.of()).mayShow(NETHER));
        Assertions.assertTrue(ShownFilter.of(List.of("world:world", "Steve"), List.of()).mayShow(NETHER));
        Assertions.assertTrue(ShownFilter.of(List.of("world:minecraft:the_nether"), List.of("world_nether/Steve")).mayShow(NETHER));
    }
}
