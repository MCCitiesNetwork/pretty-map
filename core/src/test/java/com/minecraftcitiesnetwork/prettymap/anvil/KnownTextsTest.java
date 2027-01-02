package com.minecraftcitiesnetwork.prettymap.anvil;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class KnownTextsTest {

    private int made;

    private String ask(KnownTexts texts, String text) {
        byte[] bytes = ("--" + text + "--").getBytes(StandardCharsets.UTF_8);
        return texts.get(bytes, 2, bytes.length - 2, (from, to) -> {
            this.made++;
            return new String(bytes, from, to - from, StandardCharsets.UTF_8);
        });
    }

    @Test
    void theSameBytesAreReadOnce() {
        KnownTexts texts = new KnownTexts();
        Assertions.assertSame(ask(texts, "stone"), ask(texts, "stone"));
        Assertions.assertEquals("", ask(texts, ""));
        Assertions.assertEquals(2, this.made);
    }

    @Test
    void textsWithTheSameNumberAreNotMixedUp() {
        KnownTexts texts = new KnownTexts();
        Assertions.assertEquals("Aa", ask(texts, "Aa"));
        Assertions.assertEquals("BB", ask(texts, "BB"));
    }

    @Test
    void itStaysRightHoweverManyThereAre() {
        KnownTexts texts = new KnownTexts();
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 100_000; i++) {
                Assertions.assertEquals("kind " + i, ask(texts, "kind " + i));
            }
        }
    }
}
