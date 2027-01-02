package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3fc;
import org.joml.Vector3dc;

/**
 * A model that stands somewhere without being a block, as notes have it: rounded, so that the same thing gives the same text whoever tells
 * of it, and next to its block, as most of these numbers are the same then.
 *
 * @param model as {@code props.txt} names it
 * @param x     where its middle is, in blocks, as the next two
 * @param turn  where its own directions go, and how far: three numbers for its east, three for up, three for south
 */
public record Standing(@NotNull String model, double x, double y, double z, @NotNull List<Float> turn) {

    private static final int NUMBERS = 12;
    private static final double PARTS = 10_000;
    /** What is farther away or larger stands nowhere in a world. */
    private static final double MOST = 1000;

    /**
     * Null for what nobody can see, or what has impossible numbers.
     *
     * @param kind  what its text begins with, such as {@link BlockDetail#FRAME}
     * @param at    where the entity is. Its block says to which chunk it belongs
     * @param x     where the middle of the model is, as the next two
     */
    public static @Nullable BlockDetail detail(@NotNull String kind, @NotNull String model, @NotNull Vector3dc at, double x, double y, double z, @NotNull Matrix3fc turn) {
        int blockX = (int) Math.floor(at.x());
        int blockY = (int) Math.floor(at.y());
        int blockZ = (int) Math.floor(at.z());
        double[] numbers = {x - blockX, y - blockY, z - blockZ, turn.m00(), turn.m01(), turn.m02(), turn.m10(), turn.m11(), turn.m12(), turn.m20(), turn.m21(), turn.m22()};
        StringBuilder look = new StringBuilder(kind).append(model);
        double size = 0;
        for (int i = 0; i < NUMBERS; i++) {
            if (!(Math.abs(numbers[i]) < MOST)) {
                return null;
            }
            long parts = Math.round(numbers[i] * PARTS);
            size += i < 3 ? 0 : Math.abs(parts);
            look.append(' ').append(parts);
        }
        return size == 0 ? null : new BlockDetail(blockX, blockY, blockZ, look.toString());
    }

    /** @param detail one that {@link #detail} made */
    public static @NotNull Standing of(@NotNull BlockDetail detail) {
        String[] parts = detail.look().split(" ");
        int first = parts.length - NUMBERS;
        String model = String.join(" ", List.of(parts).subList(0, first));
        double[] numbers = new double[NUMBERS];
        for (int i = 0; i < NUMBERS; i++) {
            numbers[i] = Integer.parseInt(parts[first + i]) / PARTS;
        }
        List<Float> turn = new ArrayList<>();
        for (int i = 3; i < NUMBERS; i++) {
            turn.add((float) numbers[i]);
        }
        return new Standing(model.substring(model.indexOf(':') + 1), detail.x() + numbers[0], detail.y() + numbers[1], detail.z() + numbers[2], List.copyOf(turn));
    }
}
