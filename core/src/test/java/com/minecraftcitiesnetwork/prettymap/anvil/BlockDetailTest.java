package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BlockDetailTest {

    private static final UUID SOMEBODY = UUID.fromString("0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");
    private static final String TEXTURES = TestWorld.profileOf("12ab");

    private static void write(DataOutputStream out, String name, Object value) throws IOException {
        int type = switch (value) {
            case Byte any -> 1;
            case Integer any -> 3;
            case String any -> 8;
            case List<?> any -> 9;
            case Map<?, ?> any -> 10;
            default -> 11;
        };
        if (name != null) {
            out.writeByte(type);
            out.writeUTF(name);
        }
        switch (value) {
            case Byte small -> out.writeByte(small);
            case Integer number -> out.writeInt(number);
            case String text -> out.writeUTF(text);
            case List<?> list -> {
                out.writeByte(!list.isEmpty() && list.getFirst() instanceof String ? 8 : 10);
                out.writeInt(list.size());
                for (Object one : list) {
                    write(out, null, one);
                }
            }
            case Map<?, ?> map -> {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    write(out, (String) entry.getKey(), entry.getValue());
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

    private static List<BlockDetail> read(Object... blocks) throws IOException {
        return read(Set.of(BlockDetail.Kind.values()), blocks);
    }

    private static List<BlockDetail> read(Set<BlockDetail.Kind> sought, Object... blocks) throws IOException {
        return readAs(4325, sought, blocks);
    }

    private static List<BlockDetail> readAs(int version, Set<BlockDetail.Kind> sought, Object... blocks) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        write(new DataOutputStream(bytes), "", Map.of("Status", "full", "block_entities", List.of(blocks), "sections", List.of(), "DataVersion", version));
        Map<?, ?> last = blocks.length == 0 ? Map.of("x", 0, "z", 0) : (Map<?, ?>) blocks[blocks.length - 1];
        return new ChunkNbt().details(ByteBuffer.wrap(bytes.toByteArray()), new ChunkPlace((int) last.get("x") >> 4, (int) last.get("z") >> 4), sought);
    }

    @Test
    void onlyWhatIsSoughtIsRead() throws IOException {
        Object[] blocks = {Map.of("id", "minecraft:skull", "x", 4, "y", 5, "z", 6, "profile", "Steve"),
            Map.of("id", "minecraft:banner", "x", 7, "y", 8, "z", 9, "patterns", List.of(Map.of("color", "red", "pattern", "minecraft:creeper")))};
        Assertions.assertEquals(2, read(blocks).size());
        for (BlockDetail.Kind kind : BlockDetail.Kind.values()) {
            Assertions.assertTrue(read(Set.of(kind), blocks).stream().allMatch(detail -> detail.kind() == kind));
        }
        Assertions.assertEquals(List.of(new BlockDetail(4, 5, 6, "player:Steve")), read(Set.of(BlockDetail.Kind.HEAD), blocks));
        Assertions.assertEquals(List.of(), read(Set.of(), blocks));
    }

    private static String skin(String name, Object profile) throws IOException {
        List<BlockDetail> heads = read(Map.of("id", "minecraft:chest", "x", 1, "y", 2, "z", 3),
                Map.of("id", "minecraft:skull", "x", -5, "y", 70, "z", 9, name, profile));
        if (heads.isEmpty()) {
            return null;
        }
        Assertions.assertEquals(1, heads.size());
        BlockDetail head = heads.getFirst();
        Assertions.assertEquals(List.of(-5, 70, 9), List.of(head.x(), head.y(), head.z()));
        return head.look();
    }

    private static int[] parts(UUID id) {
        return new int[] {(int) (id.getMostSignificantBits() >> 32), (int) id.getMostSignificantBits(),
                (int) (id.getLeastSignificantBits() >> 32), (int) id.getLeastSignificantBits()};
    }

    @Test
    void headsSayWhatTheyWear() throws IOException {
        Assertions.assertEquals("skin:12ab", skin("profile", Map.of("name", "Any name at all", "properties",
                List.of(Map.of("name", "other", "value", "x"), Map.of("name", "textures", "value", TEXTURES)))));
        Assertions.assertEquals("player:Steve", skin("profile", Map.of("name", "Steve")));
        Assertions.assertEquals("player:Steve", skin("profile", "Steve"));
        Assertions.assertEquals("player:" + SOMEBODY, skin("profile", Map.of("name", "Steve", "id", parts(SOMEBODY))));
    }

    @Test
    void chunksFromOldVersionsAreReadAsWell() throws IOException {
        Assertions.assertEquals("skin:12ab", skin("SkullOwner", Map.of("Id", parts(SOMEBODY), "Properties",
                Map.of("textures", List.of(Map.of("Value", TEXTURES))))));
        Assertions.assertEquals("player:Steve", skin("SkullOwner", Map.of("Name", "Steve")));
    }

    private static String patterns(String name, Object... patterns) throws IOException {
        List<BlockDetail> found = read(Map.of("id", "minecraft:banner", "x", -5, "y", 70, "z", 9, name, List.of(patterns)));
        return found.isEmpty() ? null : found.getFirst().look();
    }

    @Test
    void bannersSayTheirPatternsInEveryVersionOfTheGame() throws IOException {
        Assertions.assertEquals("banner:red=creeper light_blue=own:some/sign", patterns("patterns",
                Map.of("pattern", "minecraft:creeper", "color", "red"), Map.of("pattern", "own:some/sign", "color", "light_blue")));
        Assertions.assertEquals("banner:red=own:sign", patterns("patterns",
                Map.of("pattern", Map.of("asset_id", "own:sign", "translation_key", "any"), "color", "red")));
        Assertions.assertEquals("banner:red=creeper white=stripe_bottom", patterns("Patterns",
                Map.of("Pattern", "cre", "Color", 14), Map.of("Pattern", "bs", "Color", 0)));
        Assertions.assertEquals("banner:black=gradient", patterns("Patterns", Map.of("Pattern", "gra", "Color", 99)));
    }

    @Test
    void whatCannotBeAPatternIsLeftOut() throws IOException {
        Assertions.assertNull(patterns("patterns"));
        Assertions.assertNull(patterns("Patterns", Map.of("Pattern", "nothing", "Color", 3)));
        Assertions.assertEquals("banner:red=circle", patterns("patterns", Map.of("pattern", "Two Words", "color", "red"),
                Map.of("pattern", "creeper", "color", "octarine"), Map.of("color", "red"), Map.of("pattern", "circle", "color", "red")));
        Object[] many = Collections.nCopies(40, Map.of("pattern", "circle", "color", "red")).toArray();
        Assertions.assertEquals(16, BannerPattern.all(patterns("patterns", many).substring(BlockDetail.BANNER.length())).size());
    }

    private static String sign(int version, Map<String, Object> facts) throws IOException {
        Map<String, Object> all = new HashMap<>(facts);
        all.putAll(Map.of("id", "minecraft:sign", "x", -5, "y", 70, "z", 9));
        Assertions.assertEquals(List.of(), readAs(version, Set.of(BlockDetail.Kind.HEAD, BlockDetail.Kind.BANNER), all), "nobody reads signs without being asked to");
        List<BlockDetail> found = readAs(version, Set.of(BlockDetail.Kind.SIGN), all);
        return found.isEmpty() ? null : found.getFirst().look();
    }

    @Test
    void signsSayTheSameInEveryVersionOfTheGame() throws IOException {
        Map<String, Object> red = Map.of("text", "Hi", "color", "red", "bold", (byte) 1);
        String expected = "sign:lime*\n§l#ff5555;Hi\n\nthere";
        Assertions.assertEquals(expected, sign(4325, Map.of("front_text", Map.of("color", "lime", "has_glowing_text", (byte) 1,
                "messages", List.of(red, Map.of("", ""), Map.of("", "there"), Map.of("", ""))))));
        Assertions.assertEquals(expected, sign(3465, Map.of("front_text", Map.of("color", "lime", "has_glowing_text", (byte) 1,
                "messages", List.of("{\"text\":\"Hi\",\"color\":\"red\",\"bold\":true}", "\"\"", "\"there\"", "\"\"")))));
        Assertions.assertEquals(expected, sign(2586, Map.of("Color", "lime", "GlowingText", (byte) 1, "Text1", "{\"text\":\"§c§lHi\"}",
                "Text2", "{\"text\":\"\"}", "Text3", "{\"extra\":[\"there\"],\"text\":\"\"}", "Text4", "null")));
        Assertions.assertEquals("sign:\fblack\n\"quoted\"", sign(4325, Map.of("back_text", Map.of("messages", List.of("\"quoted\"")), "front_text", Map.of())),
                "since they are no JSON, marks around a line are part of it");
        Assertions.assertNull(sign(4325, Map.of("front_text", Map.of("messages", List.of("", " ", "", "")))));
    }

    @Test
    void whoSaysNothingUsefulIsLeftOut() throws IOException {
        Assertions.assertNull(skin("rotation", 3));
        Assertions.assertNull(skin("profile", Map.of()));
        Assertions.assertNull(skin("profile", Map.of("name", "../../etc")));
        Assertions.assertNull(skin("profile", Map.of("name", "Steve", "properties", List.of(Map.of("name", "textures", "value", "nonsense")))));
        Assertions.assertEquals(List.of(), read());
        Assertions.assertNull(BlockDetail.skin(null, null, new UUID(1, 2)), "an id that only one server knows");
    }
}
