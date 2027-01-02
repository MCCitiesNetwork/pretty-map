package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StepsTest {

    private final Steps<String> steps = new Steps<>();
    private final List<byte[]> versions = new ArrayList<>();
    private final Random random = new Random(3);

    private void change(int from, int to, int bytes) {
        byte[] now = this.versions.getLast().clone();
        for (int i = 0; i < bytes; i++) {
            now[this.random.nextInt(now.length)] = (byte) this.random.nextInt();
        }
        this.steps.add("a", from, to, ByteBuffer.wrap(this.versions.getLast()), ByteBuffer.wrap(now));
        this.versions.add(now);
    }

    @Test
    void leadsFromAnyRememberedVersionToAnyLaterOne() throws IOException {
        this.versions.add(new byte[50_000]);
        for (int i = 0; i < 10; i++) {
            change(i, i + 1, 5);
        }
        for (int from = 0; from < 10; from++) {
            byte[] answer = this.steps.between("a", from, 10);
            Assertions.assertArrayEquals(this.versions.get(10), StepsReader.apply(this.versions.get(from), answer));
            Assertions.assertTrue(answer.length < 1000);
        }
        Assertions.assertArrayEquals(this.versions.get(5),
                StepsReader.apply(this.versions.get(2), this.steps.between("a", 2, 5)));
    }

    @Test
    void saysNothingWhenItDoesNotKnowTheWholeWay() throws IOException {
        this.versions.add(new byte[50_000]);
        change(3, 4, 5);
        Assertions.assertNull(this.steps.between("a", 2, 4));
        Assertions.assertNull(this.steps.between("a", 3, 5));
        Assertions.assertNull(this.steps.between("b", 3, 4));
        // A version in between that nobody noted
        change(5, 6, 5);
        Assertions.assertNull(this.steps.between("a", 3, 6));
        Assertions.assertNotNull(this.steps.between("a", 5, 6));
    }

    @Test
    void forgetsWhenTheWholeFileIsTheBetterAnswer() throws IOException {
        this.versions.add(new byte[1000]);
        for (int i = 0; i < 20; i++) {
            change(i, i + 1, 30);
        }
        Assertions.assertNull(this.steps.between("a", 0, 20));
        Assertions.assertNotNull(this.steps.between("a", 19, 20));
    }
}
