package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoofsTest {

    private final Map<String, Object> map = new HashMap<>(Map.of("heights", Optional.of(new Heights(60, 80))));
    private final Roofs roofs = new Roofs(StandIn.of(PrettyMapApi.class, this.map));

    @Test
    void aWorldIsKnownByItsNameHoweverItIsWritten() {
        this.roofs.use(List.of(new Where(Key.key("overworld"), "World")));
        Assertions.assertEquals(80, this.roofs.at("World", 1, 2));
        Assertions.assertEquals(80, this.roofs.at("world", 1, 2));
        Assertions.assertTrue(this.roofs.isDrawn("world", 1, 2));
    }

    @Test
    void whatIsNotOnTheMapIsAsHighAsTheSea() {
        Assertions.assertEquals(63, this.roofs.at("World", 1, 2), "nobody has said which worlds there are");
        this.roofs.use(List.of(new Where(Key.key("overworld"), "World")));
        this.map.put("heights", Optional.empty());
        Assertions.assertEquals(63, this.roofs.at("World", 1, 2));
        Assertions.assertFalse(this.roofs.isDrawn("World", 1, 2) || this.roofs.isDrawn("Another", 1, 2));
    }
}
