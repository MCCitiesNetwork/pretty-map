package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Works out how displays stand, in the way the game draws them. Items and blocks that turn towards each player stand here as they were put,
 * as a map has many who look at it. Texts do turn: the page sees to that, as they are there to be read.
 */
public final class DisplayLooks {

    /** Whatever has lived for fewer ticks may be an effect that is gone again soon, such as the number of a hit. */
    public static final int YOUNG = 200;
    private static final String NOT_HELD = "none";
    private static final String AIR = "air";
    private static final String RIDERS = "Passengers";
    /** So many of them may ride on each other. Anything deeper was made to do harm. */
    private static final int DEEPEST = 64;

    /** How a display is moved, turned, sized and turned once more. */
    public record Pose(@NotNull Vector3fc move, @NotNull Quaternionfc left, @NotNull Vector3fc size, @NotNull Quaternionfc right) {
    }

    private DisplayLooks() {
    }

    /** @param item null for none */
    public static @NotNull List<BlockDetail> item(@NotNull Vector3dc at, float yaw, float pitch, @NotNull Pose pose, @Nullable ItemLook item) {
        return item == null ? List.of() : stand(at, yaw, pitch, pose, item, new Vector3f());
    }

    /** @param block its name and properties, as chunks have them */
    public static @NotNull List<BlockDetail> block(@NotNull Vector3dc at, float yaw, float pitch, @NotNull Pose pose, @NotNull String block) {
        // Also the air of caves and of the void
        return block.isEmpty() || block.endsWith(AIR) ? List.of() : stand(at, yaw, pitch, pose, ItemLook.block(block), new Vector3f(.5f));
    }

    /**
     * A text, with what it says. That must not get onto the disk: {@link DisplayTexts#withoutText} puts a number in its place.
     *
     * <p>It stands where the display is. How far it is moved from there comes before the text, as that turns along when the text does.
     */
    public static @NotNull List<BlockDetail> text(@NotNull Vector3dc at, float yaw, float pitch, @NotNull Pose pose, @NotNull DisplayText text) {
        if (text.runs().isEmpty()) {
            return List.of();
        }
        boolean isFixed = text.turns().equals(DisplayText.TURNS.getFirst());
        Matrix3f turn = isFixed ? standing(yaw, pitch) : new Matrix3f();
        Vector3f move = turn.transform(new Vector3f(pose.move));
        turn.rotate(pose.left).scale(pose.size).rotate(pose.right);
        String stand = new DisplayTexts.Stand(isFixed ? 0 : yaw, isFixed ? 0 : pitch, move.x, move.y, move.z).written();
        BlockDetail detail = Standing.detail(BlockDetail.TEXT, stand + text.written(), at, at.x(), at.y(), at.z(), turn);
        return detail == null ? List.of() : List.of(detail);
    }

    private static @NotNull Matrix3f standing(float yaw, float pitch) {
        return new Matrix3f().rotateY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(pitch));
    }

    /** @param middle where the middle of the model is before all that */
    private static @NotNull List<BlockDetail> stand(@NotNull Vector3dc at, float yaw, float pitch, @NotNull Pose pose, @NotNull ItemLook look, @NotNull Vector3f middle) {
        Matrix3f turn = standing(yaw, pitch);
        Vector3f move = turn.transform(new Vector3f(pose.move));
        turn.rotate(pose.left).scale(pose.size).rotate(pose.right);
        turn.transform(middle).add(move);
        BlockDetail detail = Standing.detail(BlockDetail.DISPLAY, look.toString(), at, at.x() + middle.x, at.y() + middle.y, at.z() + middle.z, turn);
        return detail == null ? List.of() : List.of(detail);
    }

    /**
     * What the file of a world says of one.
     *
     * @param usual how blocks are that say nothing of their properties, by {@link ItemLook#BLOCK} and their names
     */
    static @NotNull List<BlockDetail> of(@NotNull SavedEntity entity, @NotNull Vector3dc at, float yaw, float pitch, @Nullable ItemLook item, @NotNull Map<String, String> usual) {
        if (!isForAll(entity)) {
            return List.of();
        }
        if (entity.facts().containsKey("text")) {
            return text(at, yaw, pitch, pose(entity), text(entity));
        }
        if (!entity.facts().containsKey("block_state")) {
            return item(at, yaw, pitch, pose(entity), item);
        }
        String block = entity.state("block_state");
        return block(at, yaw, pitch, pose(entity), usual.getOrDefault(ItemLook.BLOCK + block, block));
    }

    private static @NotNull DisplayText text(@NotNull SavedEntity entity) {
        Map<String, Object> facts = entity.facts();
        return DisplayText.of(facts.get("text"), String.valueOf(facts.get("alignment")),
                facts.containsKey("line_width") ? (int) entity.number("line_width") : DisplayText.USUAL_WIDTH,
                entity.number("default_background") != 0 || !facts.containsKey("background") ? DisplayText.USUAL_BACKGROUND : (int) entity.number("background"),
                facts.containsKey("text_opacity") ? (int) entity.number("text_opacity") : -1, entity.number("shadow") != 0, String.valueOf(facts.get("billboard")));
    }

    /** How the item of a display is held. */
    static @NotNull String placeOf(@NotNull SavedEntity entity) {
        return String.valueOf(entity.facts().getOrDefault("item_display", NOT_HELD));
    }

    /** Whether each player can see it, and has for a while. */
    private static boolean isForAll(@NotNull SavedEntity entity) {
        Map<String, Object> facts = entity.facts();
        return !(facts.containsKey("view_range") && entity.number("view_range") <= 0)
                && !(facts.containsKey("Bukkit.visibleByDefault") && entity.number("Bukkit.visibleByDefault") == 0)
                && !(facts.containsKey("Spigot.ticksLived") && entity.number("Spigot.ticksLived") < YOUNG);
    }

    /** These and the displays that ride on displays, as statues of many parts are made like that. Whatever rides on a mob or a boat moves with it. */
    static @NotNull List<SavedEntity> withRiders(@NotNull List<SavedEntity> entities) {
        List<SavedEntity> all = new ArrayList<>();
        entities.forEach(entity -> addWithRiders(entity, all, 0));
        return all;
    }

    private static void addWithRiders(@NotNull SavedEntity entity, @NotNull List<SavedEntity> all, int depth) {
        all.add(entity);
        if (depth < DEEPEST && isDisplay(entity) && entity.facts().get(RIDERS) instanceof List<?> riders) {
            for (Object rider : riders) {
                if (rider instanceof Map<?, ?> facts) {
                    SavedEntity one = SavedEntity.riding(facts);
                    if (isDisplay(one)) {
                        addWithRiders(one, all, depth + 1);
                    }
                }
            }
        }
    }

    private static boolean isDisplay(@NotNull SavedEntity entity) {
        return String.valueOf(entity.facts().get("id")).endsWith("_display");
    }

    private static @NotNull Pose pose(@NotNull SavedEntity entity) {
        Map<?, ?> all = entity.facts().get("transformation") instanceof Map<?, ?> known ? known : Map.of();
        float[] move = numbers(all, "translation", 0, 0, 0);
        float[] left = numbers(all, "left_rotation", 0, 0, 0, 1);
        float[] size = numbers(all, "scale", 1, 1, 1);
        float[] right = numbers(all, "right_rotation", 0, 0, 0, 1);
        return new Pose(new Vector3f(move), new Quaternionf(left[0], left[1], left[2], left[3]), new Vector3f(size),
                new Quaternionf(right[0], right[1], right[2], right[3]));
    }

    private static float @NotNull [] numbers(@NotNull Map<?, ?> from, @NotNull String name, float @NotNull ... otherwise) {
        if (!(from.get(name) instanceof List<?> list) || list.size() != otherwise.length) {
            return otherwise;
        }
        float[] numbers = new float[otherwise.length];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = list.get(i) instanceof Number number ? number.floatValue() : otherwise[i];
        }
        return numbers;
    }
}
