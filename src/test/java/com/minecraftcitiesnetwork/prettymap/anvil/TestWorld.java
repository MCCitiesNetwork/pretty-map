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
import org.jetbrains.annotations.Nullable;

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
                if (content.length == 0) {
                    index.putInt(SECTOR + ((chunk.x() & 31) + (chunk.z() & 31) * 32) * 4, savedAt.applyAsInt(chunk));
                    continue;
                }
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

    /** The same with heads of players, banners and signs in the chunks. */
    public static void writeWithDetails(@NotNull Path folder, @NotNull ToIntFunction<ChunkPlace> savedAt, @NotNull Map<ChunkPlace, List<ChunkSection>> chunks,
                                      @NotNull Map<ChunkPlace, List<BlockDetail>> details) throws IOException {
        write(folder, savedAt, chunks.keySet(), chunk -> chunk(chunks.get(chunk).stream()
                .map(section -> new LitSection(section, null)).toList(), details.getOrDefault(chunk, List.of())));
    }

    /**
     * Writes the files of what is no block. A chunk without any has no place in its file, but a time, as the server does it.
     *
     * @param folder   the one beside that of the blocks
     * @param entities the facts of each: numbers, texts, whole numbers in a row, lists and maps
     */
    public static void writeEntities(@NotNull Path folder, @NotNull ToIntFunction<ChunkPlace> savedAt, @NotNull Map<ChunkPlace, List<Map<String, Object>>> entities) throws IOException {
        write(folder, savedAt, entities.keySet(), chunk -> {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!entities.get(chunk).isEmpty()) {
                try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
                    writeFact(out, "", Map.of("DataVersion", 5023, "Entities", entities.get(chunk)));
                }
            }
            return bytes.toByteArray();
        });
    }

    private static int kindOf(@NotNull Object value) {
        return switch (value) {
            case Byte ignored -> 1;
            case Integer ignored -> 3;
            case Float ignored -> 5;
            case Double ignored -> 6;
            case String ignored -> 8;
            case List<?> ignored -> 9;
            case Map<?, ?> ignored -> 10;
            case int[] ignored -> 11;
            default -> throw new IllegalArgumentException("No fact of an entity: " + value);
        };
    }

    /** @param name null within a list */
    static void writeFact(@NotNull DataOutputStream out, @Nullable String name, @NotNull Object value) throws IOException {
        if (name != null) {
            out.writeByte(kindOf(value));
            out.writeUTF(name);
        }
        switch (value) {
            case Byte number -> out.writeByte(number);
            case Integer number -> out.writeInt(number);
            case Float number -> out.writeFloat(number);
            case Double number -> out.writeDouble(number);
            case String text -> out.writeUTF(text);
            case List<?> list -> {
                out.writeByte(list.isEmpty() ? 0 : kindOf(list.getFirst()));
                out.writeInt(list.size());
                for (Object one : list) {
                    writeFact(out, null, one);
                }
            }
            case Map<?, ?> map -> {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    writeFact(out, String.valueOf(entry.getKey()), entry.getValue());
                }
                out.writeByte(0);
            }
            default -> {
                out.writeInt(((int[]) value).length);
                for (int number : (int[]) value) {
                    out.writeInt(number);
                }
            }
        }
    }

    /** As the server writes them, but for what the map steps over. */
    private static void writeDetails(@NotNull DataOutputStream out, @NotNull List<BlockDetail> details) throws IOException {
        out.writeByte(9);
        out.writeUTF("block_entities");
        out.writeByte(10);
        out.writeInt(details.size());
        for (BlockDetail head : details) {
            for (Map.Entry<String, Integer> place : Map.of("x", head.x(), "y", head.y(), "z", head.z()).entrySet()) {
                out.writeByte(3);
                out.writeUTF(place.getKey());
                out.writeInt(place.getValue());
            }
            if (head.look().startsWith(BlockDetail.BANNER)) {
                writePatterns(out, BannerPattern.all(head.look().substring(BlockDetail.BANNER.length())));
                out.writeByte(0);
                continue;
            }
            if (head.look().startsWith(BlockDetail.SIGN)) {
                writeText(out, SignText.sides(head.look()));
                out.writeByte(0);
                continue;
            }
            out.writeByte(10);
            out.writeUTF("profile");
            if (head.look().startsWith(BlockDetail.PLAYER)) {
                out.writeByte(8);
                out.writeUTF("name");
                out.writeUTF(head.look().substring(BlockDetail.PLAYER.length()));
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
                out.writeUTF(profileOf(head.look().substring(BlockDetail.SKIN.length())));
                out.writeByte(0);
            }
            out.writeByte(0);
            out.writeByte(0);
        }
    }

    /** Only the letters and the dyes, without styles. */
    private static void writeText(@NotNull DataOutputStream out, @Nullable SignText @NotNull [] sides) throws IOException {
        for (int i = 0; i < 2; i++) {
            if (sides[i] == null) {
                continue;
            }
            out.writeByte(10);
            out.writeUTF(i == 0 ? "front_text" : "back_text");
            out.writeByte(8);
            out.writeUTF("color");
            out.writeUTF(sides[i].colour());
            out.writeByte(1);
            out.writeUTF("has_glowing_text");
            out.writeByte(sides[i].isGlowing() ? 1 : 0);
            out.writeByte(9);
            out.writeUTF("messages");
            out.writeByte(8);
            out.writeInt(sides[i].lines().size());
            for (List<SignText.Run> line : sides[i].lines()) {
                // Without a version of the data it passes for an old chunk, where lines were JSON
                out.writeUTF('"' + line.stream().map(SignText.Run::text).collect(Collectors.joining()) + '"');
            }
            out.writeByte(0);
        }
    }

    private static void writePatterns(@NotNull DataOutputStream out, @NotNull List<BannerPattern> patterns) throws IOException {
        out.writeByte(9);
        out.writeUTF("patterns");
        out.writeByte(10);
        out.writeInt(patterns.size());
        for (BannerPattern pattern : patterns) {
            out.writeByte(8);
            out.writeUTF("pattern");
            out.writeUTF("minecraft:" + pattern.name());
            out.writeByte(8);
            out.writeUTF("color");
            out.writeUTF(pattern.colour());
            out.writeByte(0);
        }
    }

    /** What a profile says of a skin with this id. */
    static @NotNull String profileOf(@NotNull String skin) {
        return Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + skin + "\"}}}")
                .getBytes(StandardCharsets.UTF_8));
    }

    private static byte @NotNull [] chunk(@NotNull List<LitSection> sections, @NotNull List<BlockDetail> details) throws IOException {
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
                    out.writeInt(lit.light().remaining());
                    out.write(lit.light().array());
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
            if (!details.isEmpty()) {
                writeDetails(out, details);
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
