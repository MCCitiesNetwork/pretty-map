package com.minecraftcitiesnetwork.prettymap.web;

import java.io.ByteArrayOutputStream;
import java.util.zip.Deflater;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Packs the news of one world. Each page gets one gzip stream for as long as it is open, as each message is much like those
 * before. A packer takes 256 kB outside the heap, so all pages of a world share this one.
 *
 * <p>That works as packed bytes only say "the same as so many bytes ago". Whoever has heard those bytes can go on with them, also
 * when their stream began at another time.
 */
final class NewsPacker {

    /** So far back packed bytes can point at all. */
    static final int WINDOW = 1 << 15;
    /** So much of what came before is told to a packer that begins anew. More takes it longer than it saves. */
    static final int MEMORY = 1 << 14;
    /** Pages that have heard less than this do not wait for one of their own kind. */
    private static final int LITTLE = 512;

    private @Nullable Deflater deflater;
    private final byte[] buffer = new byte[4096];
    /** What it packed last, and how far back the next bytes may point then. */
    private @Nullable News last;
    private int reach;

    /**
     * Packs a message, unless that was done already for a page that knows about as much.
     *
     * @param heard how many bytes of the news right before it the page has heard, or 0 for something of its own
     */
    synchronized byte @NotNull [] pack(@NotNull News news, int heard) {
        // Pages that know twice as much as others are packed for on their own, so there are only a few kinds
        int enough = heard < LITTLE ? 0 : Integer.highestOneBit(Math.min(heard, MEMORY));
        for (News.Packed packed : news.packed()) {
            if (packed.kind() >= enough && packed.reach() <= heard) {
                return packed.bytes();
            }
        }
        if (this.deflater == null) {
            this.deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        }
        boolean isNext = news.isRightAfter(this.last);
        // Until it has worked, as nobody can tell what the packer remembers after it broke off
        this.last = null;
        if (!isNext || this.reach < enough || this.reach > heard) {
            this.deflater.reset();
            byte[] before = news.lastBefore(enough);
            this.deflater.setDictionary(before);
            this.reach = before.length;
        }
        this.deflater.setInput(news.text());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int count;
        do {
            count = this.deflater.deflate(this.buffer, 0, this.buffer.length, Deflater.SYNC_FLUSH);
            bytes.write(this.buffer, 0, count);
        } while (count == this.buffer.length);
        News.Packed packed = new News.Packed(Math.max(enough, this.reach), this.reach, bytes.toByteArray());
        news.packed().add(packed);
        this.last = news;
        this.reach = Math.min(WINDOW, this.reach + news.text().length);
        return packed.bytes();
    }

    /** Gives its memory back. It can be used again afterwards. */
    synchronized void letGo() {
        if (this.deflater != null) {
            this.deflater.end();
            this.deflater = null;
            this.last = null;
        }
    }
}
