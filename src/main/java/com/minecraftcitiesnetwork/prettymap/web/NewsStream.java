package com.minecraftcitiesnetwork.prettymap.web;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;

/** The gzip stream that one page gets, put together from what {@link NewsPacker} packs for all. */
final class NewsStream {

    /** The usual beginning of gzip: no name, no time, any system. */
    private static final byte[] START = {31, (byte) 139, 8, 0, 0, 0, 0, 0, 0, (byte) 255};

    private final NewsPacker packer;
    private final CRC32 check = new CRC32();
    private boolean hasStarted;
    private long size;
    /** How many bytes at the end of the stream so far were news to all, up to as many as matter. */
    private int heard;

    NewsStream(@NotNull NewsPacker packer) {
        this.packer = packer;
    }

    /** What to send for a message. Those to all have to come in their order, and none may be missing. */
    @NotNull ByteBuffer add(@NotNull News news) {
        byte[] text = news.text();
        byte[] packed = this.packer.pack(news, news.isToAll() ? this.heard : 0);
        this.heard = news.isToAll() ? Math.min(NewsPacker.WINDOW, this.heard + text.length) : 0;
        this.check.update(text);
        this.size += text.length;
        return started(ByteBuffer.wrap(packed));
    }

    /** The end of the stream: an empty last block, and what the whole of it adds up to. */
    @NotNull ByteBuffer end() {
        return started(ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).put((byte) 3).put((byte) 0)
                .putInt((int) this.check.getValue()).putInt((int) this.size).flip());
    }

    private @NotNull ByteBuffer started(@NotNull ByteBuffer packed) {
        if (this.hasStarted) {
            return packed;
        }
        this.hasStarted = true;
        return ByteBuffer.allocate(START.length + packed.remaining()).put(START).put(packed).flip();
    }
}
