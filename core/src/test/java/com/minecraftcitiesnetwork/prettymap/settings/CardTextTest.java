package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CardTextTest {

    @Test
    void linesWithoutAValueOrWithNothingNewAreLeftOut() {
        CardText text = new CardText("{name}, {size}", List.of("Always", "Size: {size}", "Owner: {owner}", "{name} of {world}"));
        Map<String, String> values = Map.of("name", "a*b", "size", "5", "owner", "", "world", "w");
        Assertions.assertEquals("a*b, 5", text.title(values));
        Assertions.assertEquals("Always\na\\*b of w", text.details(values, value -> value.replace("*", "\\*")));
    }

    @Test
    void aTitleThatIsNotThereTellsNothing() {
        CardText text = new CardText("{owner}, {size}", List.of("Size: {size}"));
        Assertions.assertEquals("", text.title(Map.of("size", "$1")));
        Assertions.assertEquals("Size: $1", text.details(Map.of("size", "$1"), value -> value));
    }
}
