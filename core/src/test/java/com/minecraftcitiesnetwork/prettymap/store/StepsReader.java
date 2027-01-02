package com.minecraftcitiesnetwork.prettymap.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/** Makes a new version out of an old one, as {@code docs/map-format.md} describes it and the page does it. */
public final class StepsReader {

    private StepsReader() {
    }

    /** @param packed what the server answered: the steps from the old version, or the whole new file */
    public static byte @NotNull [] apply(byte @NotNull [] old, byte @NotNull [] packed) throws IOException {
        byte[] content = Pack.unzip(packed);
        ByteBuffer in = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
        if (content.length < 12 || in.getLong(0) != 0x53504554532d4d4cL) {
            return content;
        }
        in.position(8);
        byte[] now = old;
        for (int left = in.getInt(); left > 0; left--) {
            int length = in.getInt();
            int sum = in.getInt();
            int end = in.getInt() + in.position();
            now = step(now, in, length);
            Assertions.assertEquals(end, in.position());
            CRC32 is = new CRC32();
            is.update(now);
            Assertions.assertEquals(sum, (int) is.getValue());
        }
        return now;
    }

    static byte @NotNull [] step(byte @NotNull [] old, @NotNull ByteBuffer in, int length) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(length);
        int from = 0;
        while (out.size() < length) {
            for (int left = number(in); left > 0; left--) {
                out.write(in.get());
            }
            int copy = number(in);
            if (copy > 0) {
                int move = number(in);
                from += move >>> 1 ^ -(move & 1);
                out.write(old, from, copy);
                from += copy;
            }
        }
        return out.toByteArray();
    }

    private static int number(@NotNull ByteBuffer in) {
        int number = 0;
        for (int shift = 0; ; shift += 7) {
            int next = in.get();
            number |= (next & 0x7f) << shift;
            if (next >= 0) {
                return number;
            }
        }
    }
}
