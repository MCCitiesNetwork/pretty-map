package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PackerTest {

    private final Packer packer = new Packer();

    @Test
    void packsWhatEverybodyCanUnpackAndTheOtherWayRound() throws IOException {
        Random random = new Random(4);
        ByteBuffer kept = ByteBuffer.allocate(0);
        for (int length : new int[] {0, 1, 300_000, 5, 70_000, 900_000, 12}) {
            ByteBuffer content = ByteBuffer.allocate(length + 100).limit(length);
            for (int i = 0; i < length; i++) {
                content.put(i, (byte) (random.nextInt(9) == 0 ? random.nextInt() : i >> 8));
            }
            byte[] wanted = Arrays.copyOf(content.array(), length);
            for (boolean isQuick : new boolean[] {true, false}) {
                byte[] zipped = this.packer.zip(content, isQuick);
                Assertions.assertArrayEquals(wanted, Pack.unzip(zipped));
                Assertions.assertEquals(!isQuick, Packer.isPacked(zipped, Packer.SMALL));
            }
            kept = this.packer.unzip(Pack.zip(wanted), kept);
            Assertions.assertArrayEquals(wanted, Arrays.copyOf(kept.array(), kept.limit()));
        }
    }

    @Test
    void refusesBrokenFiles() throws IOException {
        byte[] good = Pack.zip(new byte[5000]);
        byte[] changed = good.clone();
        changed[changed.length - 6] ^= 1;
        // What a power cut leaves: the file has its length, but its end never came to the disk
        byte[] zeros = good.clone();
        Arrays.fill(zeros, zeros.length - 8, zeros.length, (byte) 0);
        for (byte[] broken : new byte[][] {{}, Arrays.copyOf(good, good.length - 3), changed, zeros}) {
            Assertions.assertThrows(IOException.class, () -> this.packer.unzip(broken, ByteBuffer.allocate(0)));
        }
    }
}
