package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeadBookTest {

    private static final int SIZE = 4096;

    @TempDir
    private Path folder;

    private HeadBook open() throws IOException {
        return new HeadBook(this.folder.resolve("heads.bin"), SIZE);
    }

    private static byte[] dots(int seed) {
        byte[] dots = new byte[SIZE];
        new Random(seed).nextBytes(dots);
        return dots;
    }

    @Test
    void whatIsWrittenStaysForGood() throws IOException {
        HeadBook book = open();
        Assertions.assertTrue(book.put("skin:1", dots(1)));
        Assertions.assertTrue(book.put("skin:2", dots(2)));
        Assertions.assertTrue(book.put("skin:2", dots(3)), "it is here already");
        for (HeadBook now : new HeadBook[] {book, open()}) {
            Assertions.assertTrue(now.holds("skin:1"));
            Assertions.assertEquals(2, now.count());
            MapFile file = now.read(List.of(HeadBook.numberOf("skin:2"), HeadBook.numberOf("skin:1")));
            Assertions.assertTrue(file.isFixed());
            byte[] all = Pack.unzip(file.packed());
            Assertions.assertArrayEquals(dots(2), Arrays.copyOf(all, SIZE));
            Assertions.assertArrayEquals(dots(1), Arrays.copyOfRange(all, SIZE, 2 * SIZE));
        }
    }

    @Test
    void thePlaceOfASkinThatIsNotHereIsEmpty() throws IOException {
        HeadBook book = open();
        book.put("skin:1", dots(1));
        MapFile file = book.read(List.of(HeadBook.numberOf("skin:2"), HeadBook.numberOf("skin:1")));
        Assertions.assertFalse(file.isFixed(), "browsers must not keep it");
        byte[] all = Pack.unzip(file.packed());
        Assertions.assertArrayEquals(new byte[SIZE], Arrays.copyOf(all, SIZE));
        Assertions.assertArrayEquals(dots(1), Arrays.copyOfRange(all, SIZE, 2 * SIZE));
        Assertions.assertFalse(book.holds("skin:2"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> book.put("skin:3", new byte[7]));
    }

    @Test
    void twoSkinsNeverShareANumber() throws IOException {
        // Among a hundred thousand there is nearly always such a pair
        String first = null;
        String second = null;
        Map<Integer, String> seen = new HashMap<>();
        Random random = new Random(1);
        while (second == null) {
            String next = "skin:" + Long.toHexString(random.nextLong());
            first = seen.put(HeadBook.numberOf(next), next);
            second = first == null ? null : next;
        }
        HeadBook book = open();
        Assertions.assertTrue(book.hasRoomFor(second));
        Assertions.assertTrue(book.put(first, dots(1)));
        Assertions.assertFalse(book.hasRoomFor(second));
        Assertions.assertFalse(book.put(second, dots(2)));
        Assertions.assertFalse(book.holds(second));
        Assertions.assertTrue(book.holds(first));
    }
}
