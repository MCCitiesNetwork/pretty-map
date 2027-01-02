package com.minecraftcitiesnetwork.prettymap.store;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DifferenceTest {

    private final Random random = new Random(3);

    private static void check(byte @NotNull [] old, byte @NotNull [] now) {
        ByteBuffer steps = ByteBuffer.wrap(new Difference().between(ByteBuffer.wrap(old), ByteBuffer.wrap(now)));
        Assertions.assertArrayEquals(now, StepsReader.step(old, steps, now.length));
        Assertions.assertFalse(steps.hasRemaining());
    }

    private byte @NotNull [] bytes(int length, int kinds) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            out[i] = (byte) this.random.nextInt(kinds);
        }
        return out;
    }

    @Test
    void theOldAndTheDifferenceMakeTheNew() {
        for (int i = 0; i < 3000; i++) {
            byte[] old = bytes(this.random.nextInt(400), 1 + this.random.nextInt(5));
            byte[] now = old;
            for (int left = this.random.nextInt(4); left > 0; left--) {
                int from = this.random.nextInt(now.length + 1);
                int to = Math.min(now.length, from + this.random.nextInt(30));
                byte[] more = bytes(this.random.nextInt(30), 3);
                byte[] next = Arrays.copyOf(now, now.length - (to - from) + more.length);
                System.arraycopy(more, 0, next, from, more.length);
                System.arraycopy(now, to, next, from + more.length, now.length - to);
                now = next;
            }
            check(old, now);
        }
        check(new byte[0], new byte[0]);
        check(new byte[0], bytes(50, 2));
        check(bytes(50, 2), new byte[0]);
    }

    @Test
    void aSmallChangeIsSmall() {
        byte[] old = bytes(200_000, 256);
        byte[] now = Arrays.copyOf(old, old.length + 2);
        System.arraycopy(old, 90_000, now, 90_002, old.length - 90_000);
        now[20] ^= 1;
        Assertions.assertTrue(new Difference().between(ByteBuffer.wrap(old), ByteBuffer.wrap(now)).length < 30);
        check(old, now);
    }
}
