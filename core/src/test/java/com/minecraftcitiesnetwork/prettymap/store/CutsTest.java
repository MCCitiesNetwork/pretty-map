package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CutsTest {

    private final Cuts cuts = new Cuts();

    @Test
    void cutsWhereTheBytesAreOthers() {
        Random random = new Random(1);
        byte[] content = new byte[30_000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (random.nextInt(8) + (i < 10_240 ? 0 : i < 20_480 ? 100 : 200));
        }
        Assertions.assertArrayEquals(new int[] {10_240, 20_480, 30_000}, this.cuts.find(content, content.length));
        Assertions.assertArrayEquals(new int[] {9000}, this.cuts.find(content, 9000));
    }

    @Test
    void allPartsTogetherAreTheWhole() {
        Random random = new Random(2);
        for (int length : new int[] {0, 1, 511, 512, 513, 3_000_000, 70_000}) {
            byte[] content = new byte[length];
            for (int i = 0; i < length; i++) {
                content[i] = (byte) (random.nextInt(4) << i / 5000 % 6);
            }
            int before = -1;
            for (int end : this.cuts.find(content, length)) {
                Assertions.assertTrue(end > before);
                before = end;
            }
            Assertions.assertEquals(length, before);
        }
    }
}
