package com.minecraftcitiesnetwork.prettymap.players;

import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where a player is, in tenths of a block, and which way they look, from 0 to 359 degrees.
 *
 * @param face the key of their face, empty when there is none (yet), null when the map shows no faces
 */
record Spot(@NotNull UUID id, @NotNull String name, @Nullable String face, int x, int y, int z, int turn,
            @NotNull Doing doing) {

    private static final int TENTHS = 10;
    private static final int CIRCLE = 360;

    static @NotNull Spot of(@NotNull UUID id, @NotNull String name, @Nullable String face, double x, double y, double z,
                            float turn, @NotNull Doing doing) {
        return new Spot(id, name, face, tenths(x), tenths(y), tenths(z), Math.floorMod(Math.round(turn), CIRCLE), doing);
    }

    /** Of who wants to be only a pin. @param top the height of the ground or roof there, not of trees, as theirs would tell that they fly */
    static @NotNull Spot pin(@NotNull UUID id, @NotNull String name, @Nullable String face, double x, double top, double z) {
        return of(id, name, face, x, top, z, 0, Doing.UNTOLD);
    }

    private static int tenths(double blocks) {
        return (int) Math.round(blocks * TENTHS);
    }

    /** Whether pages would show the same name and face. */
    boolean isSamePlayer(@NotNull Spot other) {
        return this.id.equals(other.id) && this.name.equals(other.name)
                && Objects.equals(this.face, other.face);
    }
}
