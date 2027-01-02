package com.minecraftcitiesnetwork.prettymap.web;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** One message to all open pages of a world. {@link NewsPacker} packs it once for all that have heard much the same before. */
final class News {

    /** Comes last to a page that is cut off. */
    static final News END = own("");

    /**
     * What it looks like packed.
     *
     * @param kind  good enough for pages that have heard so many of the bytes before it, or fewer
     * @param reach only pages that have heard at least so many of them can read it
     */
    record Packed(int kind, int reach, byte @NotNull [] bytes) {
    }

    private final byte[] text;
    private final boolean isToAll;
    /** Those that were made so far. Guarded by the packer. */
    private final List<Packed> packed = new ArrayList<>(1);
    /** What all pages heard right before, or null when that is too long ago to be of use. */
    private volatile @Nullable News before;

    private News(@NotNull String text, boolean isToAll, @Nullable News before) {
        this.text = text.getBytes(StandardCharsets.UTF_8);
        this.isToAll = isToAll;
        this.before = before;
    }

    /** The next message to all pages. */
    static @NotNull News toAll(@NotNull String text, @Nullable News before) {
        return new News(text, true, before);
    }

    /** What a page hears without the others, so nothing that comes later can build on it. */
    static @NotNull News own(@NotNull String text) {
        return new News(text, false, null);
    }

    boolean isToAll() {
        return this.isToAll;
    }

    /** Whoever gets it must not change it. */
    byte @NotNull [] text() {
        return this.text;
    }

    @NotNull List<Packed> packed() {
        return this.packed;
    }

    boolean isRightAfter(@Nullable News other) {
        return other != null && this.before == other;
    }

    /** Or each would keep all that ever came before it. */
    void forgetBefore() {
        this.before = null;
    }

    /** The last bytes that pages heard before this. They may be fewer than asked for. */
    byte @NotNull [] lastBefore(int bytes) {
        List<News> last = new ArrayList<>();
        int found = 0;
        for (News next = this.before; next != null && found < bytes; next = next.before) {
            last.add(next);
            found += next.text.length;
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream(Math.min(found, bytes));
        int tooMany = Math.max(0, found - bytes);
        for (News next : last.reversed()) {
            all.write(next.text, tooMany, next.text.length - tooMany);
            tooMany = 0;
        }
        return all.toByteArray();
    }

    /** Each message in it, for tests. */
    @NotNull List<String> messages() {
        return List.of(new String(this.text, StandardCharsets.UTF_8).split("(?<=\n\n)"));
    }
}
