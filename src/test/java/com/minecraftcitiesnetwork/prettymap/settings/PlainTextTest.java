package com.minecraftcitiesnetwork.prettymap.settings;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlainTextTest {

    @Test
    void coloursOfTheGameLeaveTheTextsOfPlayers() {
        Assertions.assertEquals("Welcome to town", PlainText.of("&aWelcome §lto <red>town\n"));
        Assertions.assertEquals("", PlainText.of(null));
        Assertions.assertEquals("2 < 3", PlainText.of("2 < 3"));
    }
}
