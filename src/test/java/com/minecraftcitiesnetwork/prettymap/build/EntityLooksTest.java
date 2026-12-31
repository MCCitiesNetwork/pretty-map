package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.joml.Matrix3f;
import org.joml.Vector3d;

class EntityLooksTest {

    private static final Set<BlockDetail.Kind> ALL = Set.of(BlockDetail.Kind.values());
    private static final Map<String, String> PAINTINGS = Map.of("minecraft:match", HangingLooks.modelOf("minecraft:match", 2, 2));
    private static final ItemLook SWORD = new ItemLook("minecraft:diamond_sword", "fixed", 0, -1);

    private static List<BlockDetail> read(@NotNull Map<String, Object> facts, @NotNull String values) {
        return EntityLooks.of(new SavedEntity(facts, values.getBytes(StandardCharsets.UTF_8)), ALL, PAINTINGS);
    }

    /** One in a frame of the north wall of a block at 12, -54, -29, as the server saves it. */
    private static Map<String, Object> frame(@NotNull Object... more) {
        Map<String, Object> facts = new HashMap<>(Map.of("id", "minecraft:item_frame", "Pos", List.of(12.5, -53.5, -28.96875), "Rotation", List.of(0f, 0f),
                "Facing", (byte) 3, "ItemRotation", (byte) 0, "Item", Map.of("id", "minecraft:diamond_sword", "count", 1)));
        for (int i = 0; i < more.length; i += 2) {
            facts.put((String) more[i], more[i + 1]);
        }
        return facts;
    }

    /** Where a direction of the model goes, in tenths. */
    private static List<Long> towards(@NotNull Standing one, int axis) {
        return one.turn().subList(axis * 3, axis * 3 + 3).stream().map(part -> Math.round(part * 10.)).toList();
    }

    @Test
    void aPaintingHangsWhereItIsAndItsNorthLooksIntoTheRoom() {
        List<BlockDetail> all = read(Map.of("id", "minecraft:painting", "variant", "minecraft:match", "Pos", List.of(21., -57., -40.03125), "Rotation", List.of(180f, 0f)), "");
        Assertions.assertEquals(1, all.size());
        Assertions.assertEquals(BlockDetail.Kind.PAINTING, all.getFirst().kind());
        Assertions.assertEquals(List.of(21, -57, -41), List.of(all.getFirst().x(), all.getFirst().y(), all.getFirst().z()));
        Standing one = Standing.of(all.getFirst());
        Assertions.assertEquals(HangingLooks.modelOf("minecraft:match", 2, 2), one.model());
        Assertions.assertEquals(List.of(21., -57.), List.of(one.x(), one.y()));
        Assertions.assertEquals(-40.03125, one.z(), 1e-4);
        Assertions.assertEquals(List.of(0L, 0L, 10L), towards(one, 2), "it looks north, as its picture does");
        Standing south = Standing.of(HangingLooks.painting(new Vector3d(22, -57, -28.96875), 0, PAINTINGS.get("minecraft:match")).getFirst());
        Assertions.assertEquals(List.of(0L, 0L, -10L), towards(south, 2));
        Assertions.assertEquals(List.of(), read(Map.of("id", "minecraft:painting", "variant", "minecraft:unknown", "Pos", List.of(21., -57., -40.), "Rotation", List.of(180f, 0f)), ""));
    }

    @Test
    void anItemHangsInItsFrameOnEachSide() {
        List<List<Long>> away = List.of(List.of(0L, -10L, 0L), List.of(0L, 10L, 0L), List.of(0L, 0L, -10L), List.of(0L, 0L, 10L), List.of(-10L, 0L, 0L), List.of(10L, 0L, 0L));
        for (int side = 0; side < 6; side++) {
            List<Long> out = away.get(side);
            Vector3d at = new Vector3d(5.5 - out.get(0) * .046875, 70.5 - out.get(1) * .046875, 9.5 - out.get(2) * .046875);
            List<Standing> both = HangingLooks.frame(at, "minecraft:item_frame", side, 0, SWORD, null).stream().map(Standing::of).toList();
            Assertions.assertEquals(2, both.size());
            Standing back = both.getFirst();
            Assertions.assertEquals("#block:minecraft:item_frame[map=false] none 0.0 -1", back.model());
            Assertions.assertEquals(List.of(5.5, 70.5, 9.5), List.of(back.x(), back.y(), back.z()));
            // The model of a frame has its wood in the south of its block, which is where the wall is
            Assertions.assertEquals(out.stream().map(part -> -part).toList(), towards(back, 2));
            Standing item = both.getLast();
            Assertions.assertEquals(SWORD.toString(), item.model());
            Assertions.assertEquals(List.of(5.5 - out.get(0) * .04375, 70.5 - out.get(1) * .04375, 9.5 - out.get(2) * .04375), List.of(item.x(), item.y(), item.z()));
            // Items are turned around once more when they are drawn
            Assertions.assertEquals(out.stream().map(part -> part / 2).toList(), towards(item, 2));
        }
    }

    @Test
    void anItemIsTurnedInEighths() {
        Vector3d at = new Vector3d(5.5, 70.5, 9.03125);
        Standing item = Standing.of(HangingLooks.frame(at, null, 3, 2, SWORD, null).getFirst());
        Assertions.assertEquals(List.of(5L, 0L, 0L), towards(item, 1), "up goes to the right of whoever looks at it from the south");
        Assertions.assertEquals(9, item.z(), 1e-4, "without a frame it hangs right on the wall");
    }

    @Test
    void filesAndMemoryGiveTheSame() {
        Vector3d at = new Vector3d(12.5, -53.5, -28.96875);
        Assertions.assertEquals(HangingLooks.frame(at, "minecraft:item_frame", 3, 0, SWORD, null), read(frame(), ""));
        Assertions.assertEquals(HangingLooks.frame(at, null, 3, 5, SWORD, null), read(frame("Invisible", (byte) 1, "ItemRotation", (byte) 5), ""));
        Map<String, Object> components = Map.of("minecraft:item_model", "city:lamp", "minecraft:custom_model_data", Map.of("floats", List.of(3f)), "minecraft:dyed_color", 0x102030);
        Assertions.assertEquals(HangingLooks.frame(at, "minecraft:glow_item_frame", 3, 0, EntityLooks.item("minecraft:paper", "city:lamp", false, "fixed", 3, 0x102030), null),
                read(frame("id", "minecraft:glow_item_frame", "Item", Map.of("id", "minecraft:paper", "count", 1, "components", components)), ""));
    }

    /** Which way something goes, as a page has it in numbers. */
    private static List<Long> across(@NotNull List<Long> a, @NotNull List<Long> b) {
        return List.of(a.get(1) * b.get(2) - a.get(2) * b.get(1), a.get(2) * b.get(0) - a.get(0) * b.get(2), a.get(0) * b.get(1) - a.get(1) * b.get(0)).stream().map(part -> part / 10).toList();
    }

    private static Standing map(int side, int eighths, @NotNull String frame) {
        Vector3d at = new Vector3d(5.5, 70.5, 9.5);
        List<BlockDetail> both = HangingLooks.frame(at, frame.isEmpty() ? null : frame, side, eighths, new ItemLook("minecraft:filled_map", "fixed", 0, -1), "12");
        Assertions.assertEquals(frame.isEmpty() ? 1 : 2, both.size());
        Assertions.assertEquals(BlockDetail.Kind.MAP, both.getLast().kind());
        return Standing.of(both.getLast());
    }

    @Test
    void aMapFillsItsBlockAndLooksAwayFromTheWall() {
        List<List<Long>> away = List.of(List.of(0L, -10L, 0L), List.of(0L, 10L, 0L), List.of(0L, 0L, -10L), List.of(0L, 0L, 10L), List.of(-10L, 0L, 0L), List.of(10L, 0L, 0L));
        for (int side = 0; side < 6; side++) {
            for (int turn = 0; turn < 8; turn++) {
                Standing one = map(side, turn, "minecraft:item_frame");
                Assertions.assertEquals(away.get(side), across(towards(one, 0), towards(one, 1)), "its picture looks into the room");
                Assertions.assertEquals(towards(map(side, turn % 4, ""), 1), towards(one, 1), "four turns are a whole one");
            }
        }
        Assertions.assertEquals(9 + 1 / 16. + 1 / 128., map(3, 0, "minecraft:item_frame").z(), 1e-4, "just before the frame");
        Assertions.assertEquals(9 + 1 / 128., map(3, 0, "").z(), 1e-4);
        Assertions.assertEquals(List.of(10L, 0L, 0L), towards(map(3, 0, ""), 0));
        Assertions.assertEquals(List.of(10L, 0L, 0L), towards(map(3, 1, ""), 1), "up goes to the right of whoever looks at it from the south");
    }

    @Test
    void filesAndMemoryGiveTheSameMap() {
        Vector3d at = new Vector3d(12.5, -53.5, -28.96875);
        ItemLook item = new ItemLook("minecraft:filled_map", "fixed", 0, -1);
        List<BlockDetail> wanted = HangingLooks.frame(at, "minecraft:glow_item_frame", 3, 0, item, HangingLooks.map(12, true));
        Assertions.assertEquals(wanted, read(frame("id", "minecraft:glow_item_frame", "Item", Map.of("id", "minecraft:filled_map", "components", Map.of("minecraft:map_id", 12))), ""));
        Assertions.assertEquals(12, HangingLooks.mapIn(wanted.getLast()));
        Assertions.assertTrue(Standing.of(wanted.getLast()).model().endsWith(BlockDetail.GLOWS));
        Map<String, Object> old = frame("Item", Map.of("id", "minecraft:filled_map", "tag", Map.of("map", 7)));
        Assertions.assertEquals(HangingLooks.frame(at, "minecraft:item_frame", 3, 0, item, "7"), read(old, ""));
        Assertions.assertEquals(7, HangingLooks.mapIn(read(old, "").getLast()));
        Assertions.assertEquals(1, EntityLooks.of(new SavedEntity(old, new byte[0]), Set.of(BlockDetail.Kind.FRAME), PAINTINGS).size(), "nobody wants to see it");
        old.put("Bukkit.visibleByDefault", (byte) 0);
        Assertions.assertEquals(1, read(old, "").size(), "not everybody may see it");
        old.put("Bukkit.visibleByDefault", (byte) 1);
        Assertions.assertEquals(2, read(old, "").size());
    }

    @Test
    void whatWouldTellTooMuchOrSomethingWrongIsLeftOut() {
        List<BlockDetail> map = read(frame("Item", Map.of("id", "minecraft:filled_map", "count", 1)), "");
        Assertions.assertEquals(List.of("#block:minecraft:item_frame[map=true] none 0.0 -1"), map.stream().map(Standing::of).map(Standing::model).toList());
        Map<String, Object> head = Map.of("id", "minecraft:player_head", "count", 1, "components", Map.of("minecraft:profile", Map.of("name", "Somebody")));
        Assertions.assertEquals(1, read(frame("Item", head), "").size(), "the frame alone");
        Map<String, Object> empty = frame();
        empty.remove("Item");
        Assertions.assertEquals(1, read(empty, "").size());
        Assertions.assertEquals(List.of(), read(frame(), "..nexo:furniture.."));
        Assertions.assertEquals(List.of(), read(frame("id", "minecraft:cow"), ""));
        Assertions.assertEquals(List.of(), read(frame("Facing", (byte) 9), ""));
        Assertions.assertEquals(List.of(), EntityLooks.of(new SavedEntity(frame(), new byte[0]), Set.of(BlockDetail.Kind.PAINTING), PAINTINGS));
    }

    /** Plugins show some to one player only, such as staff. The map is for everybody. */
    @Test
    void whatOnlySomePlayersSeeIsLeftOut() {
        Assertions.assertEquals(List.of(), read(frame("Bukkit.visibleByDefault", (byte) 0), ""));
        Assertions.assertEquals(2, read(frame("Bukkit.visibleByDefault", (byte) 1), "").size());
        Map<String, Object> painting = new HashMap<>(Map.of("id", "minecraft:painting", "variant", "minecraft:match", "Pos", List.of(21., -57., -40.), "Rotation", List.of(180f, 0f)));
        Assertions.assertEquals(1, read(painting, "").size());
        painting.put("Bukkit.visibleByDefault", (byte) 0);
        Assertions.assertEquals(List.of(), read(painting, ""));
    }

    @Test
    void impossibleNumbersAreLeftOut() {
        Vector3d at = new Vector3d(1, 2, 3);
        Assertions.assertNull(Standing.detail(BlockDetail.DISPLAY, "a none 0.0 -1", at, 1, Double.NaN, 3, new Matrix3f()));
        Assertions.assertNull(Standing.detail(BlockDetail.DISPLAY, "a none 0.0 -1", at, 1, 2, 3, new Matrix3f().scale(1e9f)));
        Assertions.assertNull(Standing.detail(BlockDetail.DISPLAY, "a none 0.0 -1", at, 1, 2, 3, new Matrix3f().zero()), "nobody can see it");
    }

    @Test
    void propertiesOfBlocksAreInTheOrderOfFiles() {
        Assertions.assertEquals("minecraft:stone", EntityLooks.state("minecraft:stone"));
        Assertions.assertEquals("minecraft:oak_stairs[facing=east,half=top]", EntityLooks.state("minecraft:oak_stairs[half=top,facing=east]"));
        SavedEntity saved = new SavedEntity(Map.of("block_state", Map.of("id", "minecraft:oak_stairs", "properties", Map.of("half", "top", "facing", "east"))), new byte[0]);
        Assertions.assertEquals("minecraft:oak_stairs[facing=east,half=top]", saved.state("block_state"));
        Assertions.assertEquals("minecraft:stone", new SavedEntity(Map.of("block_state", "minecraft:stone"), new byte[0]).state("block_state"));
    }
}
