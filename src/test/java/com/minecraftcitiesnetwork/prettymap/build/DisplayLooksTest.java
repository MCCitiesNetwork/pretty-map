package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DisplayLooksTest {

    private static final Set<BlockDetail.Kind> ALL = Set.of(BlockDetail.Kind.values());
    private static final DisplayLooks.Pose PLAIN = new DisplayLooks.Pose(new Vector3f(), new Quaternionf(), new Vector3f(1), new Quaternionf());
    private static final ItemLook SWORD = new ItemLook("minecraft:diamond_sword", "none", 0, -1);

    private static List<BlockDetail> read(@NotNull Map<String, Object> facts) {
        return EntityLooks.of(new SavedEntity(facts, new byte[0]), ALL, Map.of());
    }

    private static Map<String, Object> saved(@NotNull String id, @NotNull Object... more) {
        Map<String, Object> facts = new HashMap<>(Map.of("id", "minecraft:" + id, "Pos", List.of(5.25, 70., -9.5), "Rotation", List.of(0f, 0f), "Spigot.ticksLived", DisplayLooks.YOUNG));
        for (int i = 0; i < more.length; i += 2) {
            facts.put((String) more[i], more[i + 1]);
        }
        return facts;
    }

    private static Map<String, Object> pose(@NotNull DisplayLooks.Pose pose) {
        return Map.of("translation", List.of(pose.move().x(), pose.move().y(), pose.move().z()), "scale", List.of(pose.size().x(), pose.size().y(), pose.size().z()),
                "left_rotation", List.of(pose.left().x(), pose.left().y(), pose.left().z(), pose.left().w()),
                "right_rotation", List.of(pose.right().x(), pose.right().y(), pose.right().z(), pose.right().w()));
    }

    /** Where a place of the model comes to stand, from its middle on. */
    private static Vector3f place(@NotNull Standing one, float x, float y, float z) {
        List<Float> t = one.turn();
        return new Vector3f((float) one.x() + t.get(0) * x + t.get(3) * y + t.get(6) * z, (float) one.y() + t.get(1) * x + t.get(4) * y + t.get(7) * z,
                (float) one.z() + t.get(2) * x + t.get(5) * y + t.get(8) * z);
    }

    private static void assertNear(@NotNull Vector3f wanted, @NotNull Vector3f is) {
        Assertions.assertTrue(wanted.distance(is) < .01, wanted + " but " + is);
    }

    @Test
    void eachCornerIsWhereTheGameHasIt() {
        Random chance = new Random(5);
        for (int i = 0; i < 200; i++) {
            float yaw = chance.nextFloat() * 360 - 180;
            float pitch = chance.nextFloat() * 180 - 90;
            // Also mirrored ones, and by two turns with different sizes in between also slanted ones
            DisplayLooks.Pose pose = new DisplayLooks.Pose(new Vector3f(chance.nextFloat() * 4 - 2, chance.nextFloat() * 4 - 2, chance.nextFloat() * 4 - 2),
                    new Quaternionf().rotateXYZ(chance.nextFloat() * 6, chance.nextFloat() * 6, chance.nextFloat() * 6),
                    new Vector3f(chance.nextFloat() * 6 - 3, chance.nextFloat() * 3, chance.nextFloat() * 3),
                    new Quaternionf().rotateXYZ(chance.nextFloat() * 6, chance.nextFloat() * 6, chance.nextFloat() * 6));
            // What the renderer of the game puts on its stack, step by step
            Matrix4f stack = new Matrix4f().translate(5.25f, 70, -9.5f).rotate(new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(pitch), 0))
                    .translate(pose.move()).rotate(pose.left()).scale(pose.size()).rotate(pose.right());
            Vector3d at = new Vector3d(5.25, 70, -9.5);
            Standing block = Standing.of(DisplayLooks.block(at, yaw, pitch, pose, "minecraft:stone").getFirst());
            Standing item = Standing.of(DisplayLooks.item(at, yaw, pitch, pose, SWORD).getFirst());
            for (int corner = 0; corner < 8; corner++) {
                Vector3f own = new Vector3f(corner & 1, corner >> 1 & 1, corner >> 2);
                assertNear(stack.transformPosition(new Vector3f(own)), place(block, own.x - .5f, own.y - .5f, own.z - .5f));
                assertNear(stack.transformPosition(new Vector3f(own)), place(item, own.x, own.y, own.z));
            }
        }
    }

    @Test
    void filesAndMemoryGiveTheSame() {
        DisplayLooks.Pose pose = new DisplayLooks.Pose(new Vector3f(-.5f, .25f, 1), new Quaternionf().rotateX(.3f), new Vector3f(2, -1, .1f), new Quaternionf().rotateZ(1));
        Vector3d at = new Vector3d(5.25, 70, -9.5);
        Assertions.assertEquals(DisplayLooks.block(at, 30, -12, pose, EntityLooks.state("minecraft:oak_stairs[half=top,facing=east]")),
                read(saved("block_display", "Rotation", List.of(30f, -12f), "transformation", pose(pose), "block_state",
                        Map.of("id", "minecraft:oak_stairs", "properties", Map.of("facing", "east", "half", "top")))));
        Assertions.assertEquals(DisplayLooks.item(at, 30, -12, pose, new ItemLook("minecraft:diamond_sword", "THIRDPERSON_LEFTHAND", 0, -1)),
                read(saved("item_display", "Rotation", List.of(30f, -12f), "transformation", pose(pose), "item_display", "thirdperson_lefthand", "item", Map.of("id", "minecraft:diamond_sword", "count", 1))));
        Assertions.assertEquals(DisplayLooks.item(at, 0, 0, PLAIN, SWORD), read(saved("item_display", "item", Map.of("id", "minecraft:diamond_sword", "count", 1))), "with nothing said of how it stands");
        Assertions.assertEquals(1, DisplayLooks.item(at, 0, 0, PLAIN, SWORD).size());
    }

    @Test
    void aBlockThatSaysNothingOfItsPropertiesHasTheUsualOnes() {
        Map<String, String> usual = Map.of(ItemLook.BLOCK + "minecraft:oak_stairs", "minecraft:oak_stairs[facing=north,half=bottom]");
        List<BlockDetail> looks = EntityLooks.of(new SavedEntity(saved("block_display", "block_state", "minecraft:oak_stairs"), new byte[0]), ALL, usual);
        Assertions.assertEquals(DisplayLooks.block(new Vector3d(5.25, 70, -9.5), 0, 0, PLAIN, EntityLooks.state("minecraft:oak_stairs[half=bottom,facing=north]")), looks);
        Map<String, Object> turned = Map.of("id", "minecraft:oak_stairs", "properties", Map.of("facing", "east", "half", "bottom"));
        Assertions.assertEquals("#block:minecraft:oak_stairs[facing=east,half=bottom] none 0.0 -1",
                Standing.of(EntityLooks.of(new SavedEntity(saved("block_display", "block_state", turned), new byte[0]), ALL, usual).getFirst()).model());
    }

    @Test
    void whatDoesNotBelongOnAMapIsLeftOut() {
        Object stone = "minecraft:stone";
        Assertions.assertEquals(1, read(saved("block_display", "block_state", stone)).size());
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", stone, "Spigot.ticksLived", DisplayLooks.YOUNG - 1)), "maybe an effect");
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", stone, "Bukkit.visibleByDefault", (byte) 0)), "only some players see it");
        Assertions.assertEquals(1, read(saved("block_display", "block_state", stone, "Bukkit.visibleByDefault", (byte) 1)).size());
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", stone, "view_range", 0f)));
        Assertions.assertEquals(1, read(saved("block_display", "block_state", stone, "view_range", .5f)).size());
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", "minecraft:air")));
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", "minecraft:cave_air")));
        Assertions.assertEquals(List.of(), read(saved("block_display")));
        Assertions.assertEquals(List.of(), read(saved("item_display")));
        Assertions.assertEquals(List.of(), read(saved("block_display", "block_state", stone, "transformation",
                pose(new DisplayLooks.Pose(new Vector3f(), new Quaternionf(), new Vector3f(0), new Quaternionf())))), "it has no size");
        Assertions.assertEquals(List.of(), EntityLooks.of(new SavedEntity(saved("block_display", "block_state", stone), new byte[0]), Set.of(BlockDetail.Kind.FRAME), Map.of()));
        Assertions.assertEquals(List.of(), EntityLooks.of(new SavedEntity(saved("block_display", "block_state", stone), EntityLooks.FURNITURE.getBytes(StandardCharsets.UTF_8)), ALL, Map.of()),
                "a module shows it");
    }

    @Test
    void theHeadOfAPlayerIsNotThatOfSteve() {
        Map<String, Object> head = Map.of("id", "minecraft:player_head", "count", 1, "components", Map.of("minecraft:profile", Map.of("name", "Somebody")));
        Assertions.assertEquals(List.of(), read(saved("item_display", "item", head)));
        Assertions.assertEquals(1, read(saved("item_display", "item", Map.of("id", "minecraft:player_head", "count", 1))).size());
    }

    @Test
    void whatRidesOnDisplaysShowsAndWhatRidesOnMobsDoesNot() {
        Map<String, Object> top = saved("block_display", "block_state", "minecraft:gold_block");
        Map<String, Object> middle = saved("item_display", "item", Map.of("id", "minecraft:apple", "count", 1), "Passengers", List.of(top));
        Map<String, Object> below = saved("block_display", "Passengers", List.of(middle, saved("cow"), saved("block_display", "block_state", "minecraft:stone")));
        List<SavedEntity> all = DisplayLooks.withRiders(List.of(new SavedEntity(below, new byte[0])));
        Assertions.assertEquals(List.of("minecraft:apple", "#block:minecraft:gold_block", "#block:minecraft:stone"), models(all), "the one below shows nothing itself");
        Map<String, Object> cow = saved("cow", "Passengers", List.of(middle));
        Assertions.assertEquals(List.of(), models(DisplayLooks.withRiders(List.of(new SavedEntity(cow, new byte[0])))));
        top.put("BukkitValues", Map.of(EntityLooks.FURNITURE, "chair"));
        Assertions.assertEquals(List.of("minecraft:apple", "#block:minecraft:stone"), models(DisplayLooks.withRiders(List.of(new SavedEntity(below, new byte[0])))));
    }

    private static List<String> models(@NotNull List<SavedEntity> entities) {
        return entities.stream().flatMap(entity -> EntityLooks.of(entity, ALL, Map.of()).stream()).map(detail -> Standing.of(detail).model().split(" ")[0]).toList();
    }

    @Test
    void ridersWithoutEndAreNotFollowedForever() {
        Map<String, Object> one = saved("block_display", "block_state", "minecraft:stone");
        for (int i = 0; i < 5000; i++) {
            one = saved("block_display", "block_state", "minecraft:stone", "Passengers", List.of(one));
        }
        Assertions.assertTrue(DisplayLooks.withRiders(List.of(new SavedEntity(one, new byte[0]))).size() < 100);
    }

    @Test
    void textsInFilesAndInMemoryAreTheSame() {
        DisplayLooks.Pose pose = new DisplayLooks.Pose(new Vector3f(-.5f, .25f, 1), new Quaternionf().rotateX(.3f), new Vector3f(2, 1, 1), new Quaternionf());
        Vector3d at = new Vector3d(5.25, 70, -9.5);
        Map<String, Object> words = Map.of("text", "Two; words\n", "color", "red", "extra", List.of(Map.of("text", "§lfat", "italic", (byte) 1)));
        Assertions.assertEquals(DisplayLooks.text(at, 30, -12, pose, DisplayText.of(words, "left", 90, 0x80102030, -56, true, "vertical")),
                read(saved("text_display", "Rotation", List.of(30f, -12f), "transformation", pose(pose), "text", words, "alignment", "left", "line_width", 90, "background", 0x80102030,
                        "text_opacity", (byte) 200, "shadow", (byte) 1, "billboard", "vertical")));
        Assertions.assertEquals(DisplayLooks.text(at, 0, 0, PLAIN, DisplayText.of("Hello", "center", 200, 0x40000000, -1, false, "fixed")), read(saved("text_display", "text", "Hello")),
                "with nothing said of how it looks");
        Assertions.assertEquals(read(saved("text_display", "text", "Hello")), read(saved("text_display", "text", "Hello", "background", 7, "default_background", (byte) 1)));
        Assertions.assertEquals(List.of(), read(saved("text_display", "text", "")));
        Assertions.assertEquals(List.of(), read(saved("text_display", "text", "Hello", "Bukkit.visibleByDefault", (byte) 0)));
        Assertions.assertEquals(List.of(), read(saved("text_display", "text", "Hello", "Spigot.ticksLived", 9)));
    }

    @Test
    void aTextKeepsAllThatCanBeSeenOfIt() {
        DisplayText text = DisplayText.of(List.of("a;b, c\nd", Map.of("text", "e", "color", "#010203", "bold", (byte) 1)), "right", 77, -1, 200, true, "horizontal");
        Assertions.assertEquals(text, DisplayText.read(text.written()));
        Assertions.assertEquals("a;b, c\nd", text.runs().getFirst().text());
        Assertions.assertEquals(200, text.opacity());
    }
}
