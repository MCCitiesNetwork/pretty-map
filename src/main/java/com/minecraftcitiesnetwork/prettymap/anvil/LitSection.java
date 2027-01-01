package com.minecraftcitiesnetwork.prettymap.anvil;

import java.nio.ByteBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Blocks, and how much light of lamps the server has worked out for each of them. The light is not copied, so it is only right until the next chunk is read.
 *
 * @param light four bits for each block, in the order x, z, y and the lower half of a byte first. Null: none anywhere
 * @param sky   the same for daylight. Null: none, or all of it where nothing lies above
 */
public record LitSection(@NotNull ChunkSection blocks, @Nullable ByteBuffer light, @Nullable ByteBuffer sky) {

    private static final int BLOCKS = 4096;

    public LitSection {
        // Whatever else that is, it is no light of a section
        light = light == null || light.remaining() != BLOCKS / 2 ? null : light;
        sky = sky == null || sky.remaining() != BLOCKS / 2 ? null : sky;
    }

    public LitSection(@NotNull ChunkSection blocks, byte @Nullable [] light, byte @Nullable [] sky) {
        this(blocks, light == null ? null : ByteBuffer.wrap(light), sky == null ? null : ByteBuffer.wrap(sky));
    }

    public LitSection(@NotNull ChunkSection blocks, byte @Nullable [] light) {
        this(blocks, light, null);
    }

    /** From 0 to 15. */
    public int lightAt(int block) {
        return at(this.light, block);
    }

    /** From 0 to 15, of the sun. */
    public int daylightAt(int block) {
        return at(this.sky, block);
    }

    private static int at(@Nullable ByteBuffer light, int block) {
        return light == null ? 0 : light.get(block >> 1) >> (block & 1) * 4 & 15;
    }
}
