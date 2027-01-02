package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Remembers what was made of a piece of a saved chunk. Chunks repeat the same few thousand kinds of block over and over,
 * so nearly always the text is there already, and nothing has to be read or made again.
 */
final class KnownTexts {

    /** Makes the text of the bytes from one place to another. */
    @FunctionalInterface
    interface Maker {

        @NotNull String make(int from, int to);
    }

    private record Known(int hash, byte @NotNull [] bytes, @NotNull String text) {
    }

    /** Far more than there are kinds of block. Should there ever be more, it starts again. */
    private static final int MOST = 1 << 16;

    private Known[] known = new Known[1 << 10];
    private int count;

    @NotNull String get(byte @NotNull [] in, int from, int to, @NotNull Maker maker) {
        int hash = 1;
        for (int i = from; i < to; i++) {
            hash = hash * 31 + in[i];
        }
        // The low digits of such a number are not mixed well enough for a table
        hash ^= hash >>> 15;
        int at = hash & this.known.length - 1;
        for (Known one = this.known[at]; one != null; one = this.known[at]) {
            if (one.hash == hash && Arrays.equals(one.bytes, 0, one.bytes.length, in, from, to)) {
                return one.text;
            }
            at = at + 1 & this.known.length - 1;
        }
        String text = maker.make(from, to);
        add(new Known(hash, Arrays.copyOfRange(in, from, to), text));
        return text;
    }

    private void add(@NotNull Known one) {
        if (this.count == MOST) {
            this.known = new Known[1 << 10];
            this.count = 0;
        } else if (this.count * 2 >= this.known.length) {
            Known[] before = this.known;
            this.known = new Known[before.length * 2];
            for (Known other : before) {
                if (other != null) {
                    this.known[free(other.hash)] = other;
                }
            }
        }
        this.known[free(one.hash)] = one;
        this.count++;
    }

    private int free(int hash) {
        int at = hash & this.known.length - 1;
        while (this.known[at] != null) {
            at = at + 1 & this.known.length - 1;
        }
        return at;
    }
}
