package com.minecraftcitiesnetwork.prettymap.store;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class FileBookTest {

    private static final int LEVELS = 3;
    private static final Comparator<PieceStore.Key> IN_ORDER = Comparator.comparingInt(PieceStore.Key::level).thenComparingInt(PieceStore.Key::x)
            .thenComparingInt(PieceStore.Key::z);

    private final FileBook book = new FileBook(LEVELS);
    private final Map<PieceStore.Key, FileBook.Entry> plain = new TreeMap<>(IN_ORDER);

    private static @NotNull List<String> visited(@NotNull FileBook book, int level) {
        List<String> all = new ArrayList<>();
        book.visit(level, (x, z, pieces, version) -> all.add(x + " " + z + " " + pieces + " " + version));
        return all;
    }

    private @NotNull List<String> expected(int level, int west, int north, int wide) {
        return this.plain.entrySet().stream().filter(file -> file.getKey().level() == level && file.getKey().x() >= west && file.getKey().x() < west + wide
                        && file.getKey().z() >= north && file.getKey().z() < north + wide)
                .map(file -> file.getKey().x() + " " + file.getKey().z() + " " + file.getValue().pieces() + " " + file.getValue().version()).toList();
    }

    @Test
    void itKnowsTheSameAsAPlainListAndInTheSameOrder() {
        Random random = new Random(4);
        for (int i = 0; i < 20_000; i++) {
            PieceStore.Key file = new PieceStore.Key(random.nextInt(LEVELS), random.nextInt(-40, 40), random.nextInt(-40, 40));
            if (random.nextInt(3) == 0) {
                this.book.remove(file);
                this.plain.remove(file);
            } else {
                FileBook.Entry entry = new FileBook.Entry(1 + random.nextInt(15), Integer.MAX_VALUE - random.nextInt(1000), random.nextBoolean());
                this.book.put(file, entry);
                this.plain.put(file, entry);
            }
            Assertions.assertEquals(this.plain.get(file), this.book.get(file));
        }
        Assertions.assertEquals(this.plain.size(), this.book.size());
        for (int level = 0; level < LEVELS; level++) {
            List<String> all = expected(level, -100, -100, 200);
            Assertions.assertEquals(all, visited(this.book, level));
            Assertions.assertEquals(all.size(), this.book.count(level));
        }
        List<String> some = new ArrayList<>();
        this.book.visit(1, -16, 8, 16, (x, z, pieces, version) -> some.add(x + " " + z + " " + pieces + " " + version));
        Assertions.assertEquals(expected(1, -16, 8, 16), some);
        this.book.clear();
        Assertions.assertEquals(0, this.book.size());
    }

    @Test
    void whatWaitsGoesOnWaitingWhenItChanges() {
        PieceStore.Key file = new PieceStore.Key(0, -1, 9);
        Assertions.assertFalse(this.book.letWait(file), "there is none");
        this.book.put(file, new FileBook.Entry(3, 7, true));
        Assertions.assertTrue(this.book.letWait(file));
        Assertions.assertFalse(this.book.letWait(file), "already");
        this.book.put(file, new FileBook.Entry(3, 8, true));
        Assertions.assertEquals(List.of(file), this.book.waiting(5));
        Assertions.assertTrue(this.book.takeWaiting(file));
        Assertions.assertFalse(this.book.takeWaiting(file));
        Assertions.assertEquals(new FileBook.Entry(3, 8, true), this.book.get(file));
        Assertions.assertEquals(List.of(), this.book.waiting(5));
    }
}
