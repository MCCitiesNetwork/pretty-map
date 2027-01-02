package com.minecraftcitiesnetwork.prettymap.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

@Execution(ExecutionMode.CONCURRENT)
class SqueezerTest {

    private static final int WINDOW = 1 << 15;

    private final Squeezer squeezer = new Squeezer();
    private final Packer packer = new Packer();
    private final Random random = new Random(7);

    private byte @NotNull [] squeeze(byte @NotNull [] content) {
        byte[] own = content.clone();
        this.squeezer.start(own, own.length);
        // It has to have a copy by now
        Arrays.fill(own, (byte) 1);
        while (this.squeezer.goOn()) {
            // Until it finds nothing better
        }
        return this.squeezer.finish();
    }

    /** Bytes that repeat something earlier now and then, those that are skewed, and those that repeat what is as far away as gzip can look. */
    private @NotNull List<byte[]> odd() {
        List<byte[]> contents = new ArrayList<>();
        byte[] noise = new byte[70_000];
        this.random.nextBytes(noise);
        contents.add(noise);
        for (int size : new int[] {0, 1, 2, 3, 258, 259, 300_000}) {
            contents.add(new byte[size]);
        }
        for (int kinds : new int[] {1, 2, 17, 256}) {
            for (int size : new int[] {1, 5, 40, 1000, 70_000}) {
                byte[] some = new byte[size];
                byte[] skewed = new byte[size];
                byte[] far = new byte[size];
                for (int i = 0; i < size; i++) {
                    some[i] = (byte) (this.random.nextInt(5) == 0 && i > 300 ? some[i - 1 - this.random.nextInt(300)] : this.random.nextInt(kinds));
                    skewed[i] = (byte) Math.min(kinds, (int) -(Math.log(this.random.nextDouble()) * 3));
                    far[i] = i < WINDOW ? noise[i] : far[i - WINDOW + kinds / 2 * 7];
                }
                contents.addAll(List.of(some, skewed, far));
            }
        }
        return contents;
    }

    @Test
    void whateverIsPackedComesBack() throws IOException {
        for (byte[] content : odd()) {
            byte[] zipped = squeeze(content);
            Assertions.assertTrue(Packer.isPacked(zipped, Packer.SQUEEZED));
            // The page, the plugin and whoever else reads it
            Assertions.assertArrayEquals(content, Pack.unzip(zipped));
            ByteBuffer back = this.packer.unzip(zipped, ByteBuffer.allocate(0));
            Assertions.assertArrayEquals(content, Arrays.copyOf(back.array(), back.limit()));
        }
    }

    /** Numbers of times like those of Fibonacci ask for codes that are longer than gzip has. */
    @Test
    void noCodeGetsTooLong() throws IOException {
        ByteArrayOutputStream steep = new ByteArrayOutputStream();
        for (int i = 0, one = 1, two = 1; i < 22; i++) {
            for (int k = 0; k < one; k++) {
                steep.write(i);
            }
            two += one;
            one = two - one;
        }
        byte[] content = steep.toByteArray();
        for (int i = content.length - 1; i > 0; i--) {
            int k = this.random.nextInt(i + 1);
            byte swap = content[i];
            content[i] = content[k];
            content[k] = swap;
        }
        Assertions.assertArrayEquals(content, Pack.unzip(squeeze(content)));
    }

    @Test
    void piecesTakeFewerBytesThanJavaMakesOfThem() {
        for (int kinds : new int[] {3, 9, 60}) {
            byte[] piece = DenseTest.piece(this.random, 50, kinds);
            ByteBuffer file = ByteBuffer.allocate(16 + piece.length).order(ByteOrder.LITTLE_ENDIAN).putInt(0, piece.length).put(16, piece);
            ByteBuffer dense = new Dense().shrink(file);
            byte[] content = Arrays.copyOf(dense.array(), dense.limit());
            Assertions.assertTrue(squeeze(content).length < this.packer.zip(ByteBuffer.wrap(content), false).length);
        }
    }
}
