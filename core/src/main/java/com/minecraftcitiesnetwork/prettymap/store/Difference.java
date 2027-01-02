package com.minecraftcitiesnetwork.prettymap.store;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * What makes one version of a file into the next, so that a page that has the old one need not load all of the new one.
 * It is a list of steps, each of them: how many new bytes follow, these bytes, how many bytes to copy from the old
 * file, and (unless that is 0) how far from the end of the last copy they start. {@code docs/map-format.md} describes it.
 * Keeps its memory, so use one per thread.
 */
final class Difference {

    /** So many equal bytes are worth copying. */
    private static final int WORTH = 8;
    /** So far beside the likely place it looks as well. */
    private static final int BESIDE = 4;
    private static final int TABLE = 1 << 16;
    private static final int MIX = 0x9e3779b1;

    private byte[] old;
    private int oldLength;
    private byte[] now;
    private int nowLength;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    /** One more than the last place in the old file where bytes with this sum start. */
    private final int[] places = new int[TABLE];

    /** Both from their start up to their limit. */
    byte @NotNull [] between(@NotNull ByteBuffer old, @NotNull ByteBuffer now) {
        this.old = old.array();
        this.oldLength = old.limit();
        this.now = now.array();
        this.nowLength = now.limit();
        this.out.reset();
        Arrays.fill(this.places, 0);
        byte[] found = find();
        this.old = null;
        this.now = null;
        return found;
    }

    private byte @NotNull [] find() {
        for (int i = 0; i + WORTH <= this.oldLength; i += WORTH / 2) {
            this.places[sum(this.old, i)] = i + 1;
        }
        int written = 0;
        int expected = 0;
        int at = 0;
        while (at < this.nowLength) {
            int from = place(at, expected + at - written);
            if (from < 0) {
                at++;
                continue;
            }
            int same = Arrays.mismatch(this.old, from, this.oldLength, this.now, at, this.nowLength);
            int end = same < 0 ? this.nowLength : at + same;
            while (at > written && from > 0 && this.old[from - 1] == this.now[at - 1]) {
                at--;
                from--;
            }
            literal(written, at);
            number(end - at);
            number(from - expected << 1 ^ from - expected >> 31);
            expected = from + end - at;
            at = end;
            written = end;
        }
        if (written < this.nowLength) {
            literal(written, this.nowLength);
            number(0);
        }
        return this.out.toByteArray();
    }

    /**
     * Where in the old file the most of the same bytes are, or -1. That is most likely where the last copy would go on,
     * or a little beside it when some bytes came or went.
     */
    private int place(int at, int likely) {
        int best = -1;
        int most = WORTH - 1;
        for (int beside = -BESIDE; beside <= BESIDE; beside++) {
            int same = same(likely + beside, at);
            if (same > most) {
                best = likely + beside;
                most = same;
            }
        }
        int known = at + WORTH <= this.nowLength ? this.places[sum(this.now, at)] - 1 : -1;
        return same(known, at) > most ? known : best;
    }

    /** How many bytes are the same from here on; 0 when it is not worth looking. */
    private int same(int from, int at) {
        if (from < 0 || from + WORTH > this.oldLength || at + WORTH > this.nowLength
                || this.old[from] != this.now[at] || this.old[from + 1] != this.now[at + 1]) {
            return 0;
        }
        int same = Arrays.mismatch(this.old, from, this.oldLength, this.now, at, this.nowLength);
        return same < 0 ? this.nowLength - at : same;
    }

    private static int sum(byte @NotNull [] bytes, int at) {
        int sum = 0;
        for (int i = 0; i < WORTH; i++) {
            sum = sum * 31 + bytes[at + i];
        }
        return sum * MIX >>> 16;
    }

    private void literal(int from, int to) {
        number(to - from);
        this.out.write(this.now, from, to - from);
    }

    /** Seven bits per byte, the lowest first; the eighth says that more follow. */
    private void number(int number) {
        int left = number;
        while ((left & ~0x7f) != 0) {
            this.out.write(left & 0x7f | 0x80);
            left >>>= 7;
        }
        this.out.write(left);
    }
}
