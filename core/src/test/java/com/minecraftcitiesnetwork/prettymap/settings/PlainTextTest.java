package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlainTextTest {

    @Test
    void coloursOfTheGameLeaveTheTextsOfPlayers() {
        Assertions.assertEquals("Welcome to town", PlainText.of("&aWelcome §lto <red>town\n"));
        Assertions.assertEquals("", PlainText.of(null));
        Assertions.assertEquals("2 < 3", PlainText.of("2 < 3"));
    }

    @Test
    void theColourOfATextIsTheFirstOneThatShows() {
        for (String text : List.of("<dark_aqua>Old_Mill", "<bold><dark_aqua>Old_Mill", "&3Old_Mill", "§lOld §3Mill", "&#00aaaaMount",
                "<#00aaaa>Mount", "<color:#00aaaa>Mount", "§x§0§0§a§a§a§aMount", "<red> </red><dark_aqua>Mount", "&c&3Mount",
                "<gradient:#00aaaa:#ffffff>Mount</gradient>")) {
            Assertions.assertEquals(0x00AAAA, PlainText.colourOf(text), text);
        }
        for (String text : List.of("", "Old_Mill", "&lMount", "<bold>Mount", "Tom & Jerry <3", "<red></red>Mount", "&c&rMount")) {
            Assertions.assertNull(PlainText.colourOf(text), text);
        }
        Assertions.assertNull(PlainText.colourOf(null));
    }
}
