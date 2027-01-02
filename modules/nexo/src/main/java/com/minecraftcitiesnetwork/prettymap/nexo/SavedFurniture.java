package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.EntityFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Finds the furniture in chunks that are not loaded: in the files of the world. */
final class SavedFurniture {

    /** What Nexo notes on each of its entities. */
    static final String KEY = "nexo:furniture";
    private static final String DISPLAY = "minecraft:item_display";

    private SavedFurniture() {
    }

    /** Takes a while. @param world where the world lies */
    static @NotNull Map<ChunkPlace, List<Piece>> read(@NotNull Path world, @NotNull Logger logger) {
        Map<ChunkPlace, List<Piece>> all = new HashMap<>();
        try {
            new EntityFolder(world).search(KEY, (chunk, entities) -> {
                List<Piece> pieces = entities.stream().filter(SavedFurniture::isFurniture).map(SavedFurniture::piece).toList();
                if (!pieces.isEmpty()) {
                    all.put(chunk, pieces);
                }
            }, trouble -> logger.log(Level.WARNING, "Could not read some furniture, so it is missing on the map until a player comes near it.", trouble));
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Could not read the furniture, so it is missing on the map until a player comes near it.", ex);
        }
        return all;
    }

    private static boolean isFurniture(@NotNull SavedEntity entity) {
        return DISPLAY.equals(entity.facts().get("id")) && entity.numbers("Pos").length == 3
                && new String(entity.values(), StandardCharsets.UTF_8).contains(KEY);
    }

    private static @NotNull Piece piece(@NotNull SavedEntity entity) {
        double[] place = entity.numbers("Pos");
        double[] turned = entity.numbers("Rotation");
        return new Piece(place[0], place[1], place[2], turned.length > 0 ? (float) turned[0] : 0,
                turned.length > 1 ? (float) turned[1] : 0, pose(entity), new Piece.Values(entity.values()));
    }

    private static @NotNull Pose pose(@NotNull SavedEntity entity) {
        // A command can also give it one matrix, which Nexo never does
        if (!(entity.facts().get("transformation") instanceof Map<?, ?> all)) {
            return Pose.NONE;
        }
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
            numbers[i] = ((Number) list.get(i)).floatValue();
        }
        return numbers;
    }
}
