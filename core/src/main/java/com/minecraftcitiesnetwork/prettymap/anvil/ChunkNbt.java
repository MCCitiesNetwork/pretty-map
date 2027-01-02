package com.minecraftcitiesnetwork.prettymap.anvil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Takes the blocks and biomes out of saved chunks and steps over everything else, which is most of it. For one thread at a time, as
 * it remembers names from chunk to chunk.
 */
final class ChunkNbt {

    private static final int INT = 3;
    private static final int BYTE_ARRAY = 7;
    private static final int STRING = 8;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;
    private static final int INT_ARRAY = 11;
    private static final int LONG_ARRAY = 12;
    private static final int WIDE = 16;
    private static final List<String> PLACE = List.of("x", "y", "z");
    private static final Set<String> SIGN = Set.of("front_text", "back_text", "Text1", "Text2", "Text3", "Text4", "Color", "GlowingText");
    /** Since this version of the data, which came with Minecraft 1.21.5, lines of signs are no JSON any more. */
    private static final int WITHOUT_JSON = 4290;

    private final KnownTexts names = new KnownTexts();
    private final KnownTexts states = new KnownTexts();
    private final KnownTexts.Maker readName = (from, to) -> new String(this.in.array(), from, to - from, StandardCharsets.UTF_8);
    /** Most sections have a single biome, and each of those is kept only once. */
    private final Map<String, Biomes> biomes = new HashMap<>();
    private ByteBuffer in = ByteBuffer.allocate(0);

    /** @param nbt starts with a chunk; what comes after it does not matter */
    @NotNull List<ChunkSection> sections(@NotNull ByteBuffer nbt) {
        List<ChunkSection> sections = new ArrayList<>();
        read(nbt, false, section -> sections.add(section.blocks()));
        return sections;
    }

    /** The same with the light of lamps, which most of the map has no use for. It is a part of what was given. */
    @NotNull List<LitSection> litSections(@NotNull ByteBuffer nbt) {
        List<LitSection> sections = new ArrayList<>();
        read(nbt, true, sections::add);
        return sections;
    }

    private void read(@NotNull ByteBuffer nbt, boolean hasLight, @NotNull Consumer<LitSection> to) {
        this.in = nbt;
        this.in.get();
        string();
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            if (string().equals("sections") && type == LIST) {
                int kind = this.in.get();
                for (int left = this.in.getInt(); left > 0; left--) {
                    LitSection section = kind == COMPOUND ? section(hasLight) : null;
                    if (section != null) {
                        to.accept(section);
                    }
                }
            } else {
                skip(type);
            }
        }
    }

    /** A sign whose text can only be read once the version of its chunk is known. */
    private record Written(int x, int y, int z, @NotNull Map<String, Object> facts) {
    }

    /**
     * What the chunk knows of its blocks besides their kinds: all in one go, as unpacking a chunk takes most of the time.
     *
     * @param chunk  where it lies, which counts more than what its blocks say: somebody may have copied its file to another place
     * @param sought only blocks of these kinds
     */
    @NotNull List<BlockDetail> details(@NotNull ByteBuffer nbt, @NotNull ChunkPlace chunk, @NotNull Set<BlockDetail.Kind> sought) {
        this.in = nbt;
        this.in.get();
        string();
        List<BlockDetail> details = new ArrayList<>();
        List<Written> signs = new ArrayList<>();
        int version = 0;
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            String name = string();
            if (name.equals("DataVersion") && type == INT) {
                version = this.in.getInt();
            } else if (name.equals("block_entities") && type == LIST) {
                int kind = this.in.get();
                for (int left = this.in.getInt(); left > 0; left--) {
                    BlockDetail detail = null;
                    if (kind == COMPOUND) {
                        detail = detail(chunk, sought, signs);
                    } else {
                        skip(kind);
                    }
                    if (detail != null) {
                        details.add(detail);
                    }
                }
            } else {
                skip(type);
            }
        }
        for (Written sign : signs) {
            String look = sign.facts.containsKey("Text1") ? SignText.look(SignText.readOld(sign.facts), null)
                    : SignText.look(SignText.read(sign.facts.get("front_text"), version < WITHOUT_JSON), SignText.read(sign.facts.get("back_text"), version < WITHOUT_JSON));
            if (look != null) {
                details.add(new BlockDetail(sign.x, sign.y, sign.z, look));
            }
        }
        return details;
    }

    /** Null when nothing about the block can be seen that its kind does not say already, or when it is a sign, which goes to the others. */
    private @Nullable BlockDetail detail(@NotNull ChunkPlace chunk, @NotNull Set<BlockDetail.Kind> sought, @NotNull List<Written> signs) {
        int[] place = new int[3];
        String look = null;
        Map<String, Object> written = null;
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            String name = string();
            if (type == INT && PLACE.contains(name)) {
                place[PLACE.indexOf(name)] = this.in.getInt();
            } else if (sought.contains(BlockDetail.Kind.HEAD) && (name.equals("profile") || name.equals("SkullOwner"))) {
                look = skin(value(type));
            } else if (sought.contains(BlockDetail.Kind.BANNER) && type == LIST && (name.equals("patterns") || name.equals("Patterns"))) {
                look = BannerPattern.look(((List<?>) value(type)).stream().map(BannerPattern::read).toList());
            } else if (SIGN.contains(name) && sought.contains(BlockDetail.Kind.SIGN)) {
                written = written == null ? new HashMap<>() : written;
                written.put(name, value(type));
            } else {
                skip(type);
            }
        }
        int x = chunk.x() * WIDE + (place[0] & WIDE - 1);
        int z = chunk.z() * WIDE + (place[2] & WIDE - 1);
        // Others have a colour as well
        if (written != null && (written.containsKey("front_text") || written.containsKey("Text1"))) {
            signs.add(new Written(x, place[1], z, written));
        }
        return look == null ? null : new BlockDetail(x, place[1], z, look);
    }

    /** Before Minecraft 1.20.5 most names began with a capital letter, and chunks stay as they are until somebody comes near. */
    private static @Nullable String skin(@NotNull Object profile) {
        if (!(profile instanceof Map<?, ?> all)) {
            return BlockDetail.skin(null, String.valueOf(profile), null);
        }
        String textures = null;
        if (first(all, "properties", "Properties") instanceof Object properties) {
            List<?> list = properties instanceof Map<?, ?> named && named.get("textures") instanceof List<?> old ? old
                    : properties instanceof List<?> now ? now : List.of();
            for (Object one : list) {
                if (one instanceof Map<?, ?> property && "textures".equals(property.containsKey("name") ? property.get("name") : "textures")) {
                    textures = first(property, "value", "Value") instanceof String value ? value : textures;
                }
            }
        }
        UUID id = first(all, "id", "Id") instanceof int[] parts && parts.length == 4
                ? new UUID(whole(parts[0], parts[1]), whole(parts[2], parts[3])) : null;
        return BlockDetail.skin(textures, first(all, "name", "Name") instanceof String name ? name : null, id);
    }

    private static long whole(int high, int low) {
        return (long) high << Integer.SIZE | low & 0xffffffffL;
    }

    /** @param nbt starts with a chunk of a folder of entities, which are few enough to be read as a whole */
    @NotNull List<SavedEntity> entities(@NotNull ByteBuffer nbt) {
        this.in = nbt;
        this.in.get();
        string();
        List<SavedEntity> entities = new ArrayList<>();
        int version = WITHOUT_JSON;
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            String name = string();
            if (name.equals("DataVersion") && type == INT) {
                version = this.in.getInt();
            } else if (name.equals("Entities") && type == LIST) {
                int kind = this.in.get();
                for (int left = this.in.getInt(); left > 0; left--) {
                    if (kind == COMPOUND) {
                        entities.add(entity());
                    } else {
                        skip(kind);
                    }
                }
            } else {
                skip(type);
            }
        }
        // Texts of displays were JSON then, as those of signs
        return version >= WITHOUT_JSON ? entities : entities.stream().map(entity -> new SavedEntity(withoutJson(entity.facts()), entity.values())).toList();
    }

    private static @NotNull Map<String, Object> withoutJson(@NotNull Map<?, ?> facts) {
        Map<String, Object> all = new HashMap<>();
        facts.forEach((name, fact) -> all.put(String.valueOf(name), name.equals("text") ? SignText.parse(fact)
                : name.equals("Passengers") && fact instanceof List<?> riders ? riders.stream().map(one -> one instanceof Map<?, ?> rider ? withoutJson(rider) : one).toList() : fact));
        return all;
    }

    private @NotNull SavedEntity entity() {
        Map<String, Object> facts = new HashMap<>();
        byte[] values = new byte[0];
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            String name = string();
            if (name.equals("BukkitValues") && type == COMPOUND) {
                int from = this.in.position();
                skip(type);
                // As a whole of its own: what it is, and an empty name
                values = new byte[3 + this.in.position() - from];
                values[0] = COMPOUND;
                this.in.get(from, values, 3, values.length - 3);
            } else if (SavedEntity.FACTS.contains(name)) {
                facts.put(name, value(type));
            } else {
                skip(type);
            }
        }
        return new SavedEntity(facts, values);
    }

    private @Nullable LitSection section(boolean hasLight) {
        int y = 0;
        Blocks blocks = null;
        Biomes biomes = Biomes.PLAINS;
        ByteBuffer light = null;
        ByteBuffer sky = null;
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            switch (string()) {
                case "Y" -> y = ((Number) value(type)).intValue();
                case "block_states" -> blocks = blocks(type);
                case "biomes" -> biomes = biomes(type);
                case "BlockLight" -> light = light(type, hasLight);
                case "SkyLight" -> sky = light(type, hasLight);
                default -> skip(type);
            }
        }
        return blocks == null || blocks.kinds.length == 0 ? null
                : new LitSection(new ChunkSection(y, blocks.kinds, blocks.data, biomes), light, sky);
    }

    private @Nullable ByteBuffer light(int type, boolean isWanted) {
        if (type != BYTE_ARRAY || !isWanted) {
            skip(type);
            return null;
        }
        int length = this.in.getInt();
        ByteBuffer light = this.in.slice(this.in.position(), length);
        this.in.position(this.in.position() + length);
        return light;
    }

    private record Blocks(@NotNull String @NotNull [] kinds, long @Nullable [] data) {
    }

    private @Nullable Blocks blocks(int type) {
        // A section of one kind of block may be saved as the bare list of its kinds.
        if (type == LIST) {
            return new Blocks(kinds(), null);
        }
        if (type != COMPOUND) {
            skip(type);
            return null;
        }
        String[] kinds = new String[0];
        long[] data = null;
        for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
            String name = string();
            if (name.equals("palette") && kind == LIST) {
                kinds = kinds();
            } else if (name.equals("data") && kind == LONG_ARRAY) {
                data = (long[]) value(kind);
            } else {
                skip(kind);
            }
        }
        return new Blocks(kinds, data);
    }

    private @NotNull Biomes biomes(int type) {
        if (type != COMPOUND) {
            skip(type);
            return Biomes.PLAINS;
        }
        String[] names = new String[0];
        long[] data = null;
        for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
            String name = string();
            if (name.equals("palette") && kind == LIST) {
                names = biomeNames();
            } else if (name.equals("data") && kind == LONG_ARRAY) {
                data = (long[]) value(kind);
            } else {
                skip(kind);
            }
        }
        if (names.length > 1 && data != null) {
            return new Biomes(names, data);
        }
        return names.length == 0 ? Biomes.PLAINS
                : this.biomes.computeIfAbsent(names[0], name -> new Biomes(new String[] {name}, null));
    }

    private @NotNull String @NotNull [] biomeNames() {
        int type = this.in.get();
        String[] names = new String[Math.max(0, this.in.getInt())];
        for (int i = 0; i < names.length; i++) {
            names[i] = type == STRING ? string() : String.valueOf(value(type));
        }
        return names;
    }

    private @NotNull String @NotNull [] kinds() {
        int type = this.in.get();
        String[] kinds = new String[Math.max(0, this.in.getInt())];
        KnownTexts.Maker readState = (start, end) -> {
            this.in.position(start);
            String name = stateName(value(type));
            this.in.position(end);
            return name;
        };
        for (int i = 0; i < kinds.length; i++) {
            int from = this.in.position();
            skip(type);
            kinds[i] = this.states.get(this.in.array(), from, this.in.position(), readState);
        }
        return kinds;
    }

    /** The block's name with its properties in alphabetical order, as {@code name[a=1,b=2]}. */
    static @NotNull String stateName(@Nullable Object kind) {
        if (!(kind instanceof Map<?, ?> map)) {
            return String.valueOf(kind);
        }
        Object name = first(map, "Name", "id", "");
        Object properties = first(map, "Properties", "properties", "Properties");
        if (!(properties instanceof Map<?, ?> values) || values.isEmpty()) {
            return String.valueOf(name);
        }
        StringBuilder out = new StringBuilder(String.valueOf(name)).append('[');
        new TreeMap<>(values).forEach((key, value) -> out.append(key).append('=').append(value).append(','));
        out.setCharAt(out.length() - 1, ']');
        return out.toString();
    }

    private static @Nullable Object first(@NotNull Map<?, ?> map, @NotNull String... keys) {
        for (String key : keys) {
            if (map.get(key) != null) {
                return map.get(key);
            }
        }
        return null;
    }

    /** @param nbt the file of a map that players can hold. Null when it says nothing of colours */
    byte @Nullable [] colours(@NotNull ByteBuffer nbt) {
        this.in = nbt;
        this.in.get();
        string();
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            if (!string().equals("data") || type != COMPOUND) {
                skip(type);
                continue;
            }
            for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
                if (string().equals("colors") && kind == BYTE_ARRAY) {
                    byte[] colours = new byte[this.in.getInt()];
                    this.in.get(colours);
                    return colours;
                }
                skip(kind);
            }
        }
        return null;
    }

    private @NotNull Object value(int type) {
        return switch (type) {
            case 1 -> this.in.get();
            case 2 -> this.in.getShort();
            case INT -> this.in.getInt();
            case 4 -> this.in.getLong();
            case 5 -> this.in.getFloat();
            case 6 -> this.in.getDouble();
            case STRING -> text();
            case LIST -> {
                int kind = this.in.get();
                int count = this.in.getInt();
                List<Object> list = new ArrayList<>(Math.max(0, Math.min(count, 4096)));
                for (int i = 0; i < count; i++) {
                    list.add(value(kind));
                }
                yield list;
            }
            case COMPOUND -> {
                Map<String, Object> map = new LinkedHashMap<>();
                for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
                    String name = string();
                    map.put(name, value(kind));
                }
                yield map;
            }
            case INT_ARRAY -> {
                int[] ints = new int[this.in.getInt()];
                this.in.asIntBuffer().get(ints);
                move(ints.length * 4);
                yield ints;
            }
            case LONG_ARRAY -> {
                long[] longs = new long[this.in.getInt()];
                this.in.asLongBuffer().get(longs);
                move(longs.length * 8);
                yield longs;
            }
            default -> {
                skip(type);
                yield "";
            }
        };
    }

    private void skip(int type) {
        switch (type) {
            case 1 -> move(1);
            case 2 -> move(2);
            case 3, 5 -> move(4);
            case 4, 6 -> move(8);
            case BYTE_ARRAY -> move(this.in.getInt());
            case STRING -> move(this.in.getShort() & 0xffff);
            case INT_ARRAY -> move(this.in.getInt() * 4);
            case LONG_ARRAY -> move(this.in.getInt() * 8);
            case LIST -> {
                int kind = this.in.get();
                for (int left = this.in.getInt(); left > 0; left--) {
                    skip(kind);
                }
            }
            case COMPOUND -> {
                for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
                    move(this.in.getShort() & 0xffff);
                    skip(kind);
                }
            }
            default -> throw new IllegalArgumentException("Unknown kind of data in a chunk: " + type);
        }
    }

    private void move(int bytes) {
        this.in.position(this.in.position() + bytes);
    }

    /** What stands somewhere as a value. Hardly any comes twice, so none is remembered. */
    private @NotNull String text() {
        int length = this.in.getShort() & 0xffff;
        String text = new String(this.in.array(), this.in.position(), length, StandardCharsets.UTF_8);
        move(length);
        return text;
    }

    private @NotNull String string() {
        int length = this.in.getShort() & 0xffff;
        int from = this.in.position();
        move(length);
        return this.names.get(this.in.array(), from, from + length, this.readName);
    }
}
