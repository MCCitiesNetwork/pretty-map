package com.minecraftcitiesnetwork.prettymap.nexo;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A piece of furniture as it stands in the world. Nexo keeps an entity for each, on which it notes what it is.
 *
 * @param yaw    in degrees, as the pitch
 * @param own    how the entity itself is moved, turned and sized
 * @param values what is noted on it
 */
record Piece(double x, double y, double z, float yaw, float pitch, @NotNull Pose own, @NotNull Values values) {

    /** What is noted on an entity, as Bukkit writes that down. Pieces with the same look the same. */
    record Values(byte @NotNull [] bytes) {

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Values values && Arrays.equals(this.bytes, values.bytes);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(this.bytes);
        }
    }
}
