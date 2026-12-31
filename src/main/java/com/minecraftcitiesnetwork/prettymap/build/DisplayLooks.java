package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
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
 * Works out how displays of items and blocks stand, in the way the game draws them. One that turns towards each player stands here as it
 * was put, as a map has many who look at it.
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

    /** @param middle where the middle of the model is before all that */
    private static @NotNull List<BlockDetail> stand(@NotNull Vector3dc at, float yaw, float pitch, @NotNull Pose pose, @NotNull ItemLook look, @NotNull Vector3f middle) {
        Matrix3f turn = new Matrix3f().rotateY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(pitch));
        Vector3f move = turn.transform(new Vector3f(pose.move));
        turn.rotate(pose.left).scale(pose.size).rotate(pose.right);
        turn.transform(middle).add(move);
        BlockDetail detail = Standing.detail(BlockDetail.DISPLAY, look.toString(), at, at.x() + middle.x, at.y() + middle.y, at.z() + middle.z, turn);
        return detail == null ? List.of() : List.of(detail);
    }

    /** What the file of a world says of one. */
    static @NotNull List<BlockDetail> of(@NotNull SavedEntity entity, @NotNull Vector3dc at, float yaw, float pitch, @Nullable ItemLook item) {
        if (!isForAll(entity)) {
            return List.of();
        }
        return entity.facts().containsKey("block_state") ? block(at, yaw, pitch, pose(entity), entity.state("block_state")) : item(at, yaw, pitch, pose(entity), item);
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
