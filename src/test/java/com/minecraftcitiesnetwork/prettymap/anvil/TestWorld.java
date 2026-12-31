package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;
import net.jpountz.lz4.LZ4BlockOutputStream;
import org.jetbrains.annotations.NotNull;

/** Writes small worlds: every chunk is one section of one kind of block, with a second kind in the first place. */
public final class TestWorld {

    private static final int SECTOR = 4096;

    private TestWorld() {
    }

    /** All chunks of region 0, 0. */
    public static void write(@NotNull Path folder, int savedAt, @NotNull String block, @NotNull String first)
            throws IOException {
        write(folder, savedAt, block, first, 2);
    }

    /** @param packing how the server would pack them: 1 is gzip, 2 is deflate, 3 is not at all, 4 is LZ4 */
    static void write(@NotNull Path folder, int savedAt, @NotNull String block, @NotNull String first, int packing)
            throws IOException {
        byte[] chunk = chunk(block, first, packing);
        ByteBuffer file = ByteBuffer.allocate(SECTOR * (2 + RegionFolder.CHUNKS));
        for (int i = 0; i < RegionFolder.CHUNKS; i++) {
            file.putInt(i * 4, 2 + i << 8 | 1);
            file.putInt(SECTOR + i * 4, savedAt);
            file.position((2 + i) * SECTOR).putInt(chunk.length + 1).put((byte) packing).put(chunk);
        }
        Files.createDirectories(folder);
        Files.write(folder.resolve("r.0.0.mca"), file.array());
    }

    /** Writes the region files of some chunks, as they are now. */
    public static void write(@NotNull Path folder, int savedAt, @NotNull Collection<ChunkPlace> chunks,
                             @NotNull Function<ChunkPlace, List<ChunkSection>> blocks) throws IOException {
        writeLit(folder, savedAt, chunks, blocks.andThen(sections -> sections.stream().map(section -> new LitSection(section, null)).toList()));
    }

    /** The same with the light of lamps. */
    public static void writeLit(@NotNull Path folder, int savedAt, @NotNull Collection<ChunkPlace> chunks,
                                @NotNull Function<ChunkPlace, List<LitSection>> blocks) throws IOException {
        write(folder, chunk -> savedAt, chunks, chunk -> chunk(blocks.apply(chunk), List.of()));
    }

    @FunctionalInterface
    private interface Content {

        byte @NotNull [] of(@NotNull ChunkPlace chunk) throws IOException;
    }

    private static void write(@NotNull Path folder, @NotNull ToIntFunction<ChunkPlace> savedAt, @NotNull Collection<ChunkPlace> chunks,
                              @NotNull Content contents) throws IOException {
        Files.createDirectories(folder);
        Map<ChunkPlace, List<ChunkPlace>> regions = chunks.stream().collect(Collectors.groupingBy(
                chunk -> new ChunkPlace(chunk.x() >> 5, chunk.z() >> 5)));
        for (Map.Entry<ChunkPlace, List<ChunkPlace>> region : regions.entrySet()) {
            ByteBuffer index = ByteBuffer.allocate(SECTOR * 2);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (ChunkPlace chunk : region.getValue()) {
                byte[] content = contents.of(chunk);
                int sectors = Math.ceilDiv(content.length + 5, SECTOR);
                int place = (chunk.x() & 31) + (chunk.z() & 31) * 32;
                index.putInt(place * 4, 2 + all.size() / SECTOR << 8 | sectors);
                index.putInt(SECTOR + place * 4, savedAt.applyAsInt(chunk));
                all.writeBytes(ByteBuffer.allocate(sectors * SECTOR).putInt(content.length + 1).put((byte) 2).put(content)
                        .array());
            }
            Path file = folder.resolve("r." + region.getKey().x() + "." + region.getKey().z() + ".mca");
            Files.write(file, index.array());
            Files.write(file, all.toByteArray(), StandardOpenOption.APPEND);
        }
    }

    /** The same with the heads of players that stand in the chunks. */
    public static void writeWithHeads(@NotNull Path folder, @NotNull ToIntFunction<ChunkPlace> savedAt, @NotNull Map<ChunkPlace, List<ChunkSection>> chunks,
                                      @NotNull Map<ChunkPlace, List<PlacedHead>> heads) throws IOException {
        write(folder, savedAt, chunks.keySet(), chunk -> chunk(chunks.get(chunk).stream()
                .map(section -> new LitSection(section, null)).toList(), heads.getOrDefault(chunk, List.of())));
    }

    /** As the server writes them, but for what the map steps over. */
    private static void writeHeads(@NotNull DataOutputStream out, @NotNull List<PlacedHead> heads) throws IOException {
        out.writeByte(9);
        out.writeUTF("block_entities");
        out.writeByte(10);
        out.writeInt(heads.size());
        for (PlacedHead head : heads) {
            for (Map.Entry<String, Integer> place : Map.of("x", head.x(), "y", head.y(), "z", head.z()).entrySet()) {
                out.writeByte(3);
                out.writeUTF(place.getKey());
                out.writeInt(place.getValue());
            }
            out.writeByte(10);
            out.writeUTF("profile");
            if (head.skin().startsWith(PlacedHead.PLAYER)) {
                out.writeByte(8);
                out.writeUTF("name");
                out.writeUTF(head.skin().substring(PlacedHead.PLAYER.length()));
            } else {
                out.writeByte(9);
                out.writeUTF("properties");
                out.writeByte(10);
                out.writeInt(1);
                out.writeByte(8);
                out.writeUTF("name");
                out.writeUTF("textures");
                out.writeByte(8);
                out.writeUTF("value");
                out.writeUTF(profileOf(head.skin().substring(PlacedHead.SKIN.length())));
                out.writeByte(0);
            }
            out.writeByte(0);
            out.writeByte(0);
        }
    }

    /** What a profile says of a skin with this id. */
    static @NotNull String profileOf(@NotNull String skin) {
        return Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + skin + "\"}}}")
                .getBytes(StandardCharsets.UTF_8));
    }

    private static byte @NotNull [] chunk(@NotNull List<LitSection> sections, @NotNull List<PlacedHead> heads) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(10);
            out.writeInt(sections.size());
            for (LitSection lit : sections) {
                ChunkSection section = lit.blocks();
                if (lit.light() != null) {
                    out.writeByte(7);
                    out.writeUTF("BlockLight");
                    out.writeInt(lit.light().length);
                    out.write(lit.light());
                }
                out.writeByte(1);
                out.writeUTF("Y");
                out.writeByte(section.y());
                out.writeByte(10);
                out.writeUTF("block_states");
                out.writeByte(9);
                out.writeUTF("palette");
                out.writeByte(8);
                out.writeInt(section.kinds().length);
                for (String kind : section.kinds()) {
                    out.writeUTF(kind);
                }
                if (section.data() != null) {
                    out.writeByte(12);
                    out.writeUTF("data");
                    out.writeInt(section.data().length);
                    for (long packed : section.data()) {
                        out.writeLong(packed);
                    }
                }
                out.writeByte(0);
                writeBiomes(out, section.biomes());
                out.writeByte(0);
            }
            if (!heads.isEmpty()) {
                writeHeads(out, heads);
            }
            out.writeByte(0);
        }
        return deflate(bytes.toByteArray());
    }

    /** All at once, as many small steps would take longer than all else, and quickly, as nobody keeps these files. */
    private static byte @NotNull [] deflate(byte @NotNull [] content) throws IOException {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (Deflater quick = new Deflater(Deflater.BEST_SPEED); DeflaterOutputStream out = new DeflaterOutputStream(packed, quick)) {
            out.write(content);
        }
        return packed.toByteArray();
    }

    private static void writeBiomes(@NotNull DataOutputStream out, @NotNull Biomes biomes) throws IOException {
        out.writeByte(10);
        out.writeUTF("biomes");
        out.writeByte(9);
        out.writeUTF("palette");
        out.writeByte(8);
        out.writeInt(biomes.names().length);
        for (String name : biomes.names()) {
            out.writeUTF(name);
        }
        if (biomes.data() != null) {
            out.writeByte(12);
            out.writeUTF("data");
            out.writeInt(biomes.data().length);
            for (long packed : biomes.data()) {
                out.writeLong(packed);
            }
        }
        out.writeByte(0);
    }

    private static byte @NotNull [] chunk(@NotNull String block, @NotNull String first, int packing)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(switch (packing) {
            case 1 -> new GZIPOutputStream(bytes);
            case 2 -> new DeflaterOutputStream(bytes);
            case 4 -> new LZ4BlockOutputStream(bytes);
            default -> bytes;
        })) {
            out.writeByte(10);
            out.writeUTF("");
            // Something to step over
            out.writeByte(11);
            out.writeUTF("Heightmaps");
            out.writeInt(2);
            out.writeLong(5);
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF("Y");
            out.writeByte(4);
            out.writeByte(10);
            out.writeUTF("block_states");
            out.writeByte(9);
            out.writeUTF("palette");
            out.writeByte(10);
            out.writeInt(2);
            for (String name : new String[] {block, first}) {
                out.writeByte(8);
                out.writeUTF("Name");
                out.writeUTF(name);
                out.writeByte(10);
                out.writeUTF("Properties");
                out.writeByte(8);
                out.writeUTF("b");
                out.writeUTF("2");
                out.writeByte(8);
                out.writeUTF("a");
                out.writeUTF("1");
                out.writeByte(0);
                out.writeByte(0);
            }
            out.writeByte(12);
            out.writeUTF("data");
            out.writeInt(256);
            out.writeLong(1);
            for (int i = 1; i < 256; i++) {
                out.writeLong(0);
            }
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        return bytes.toByteArray();
    }
}
