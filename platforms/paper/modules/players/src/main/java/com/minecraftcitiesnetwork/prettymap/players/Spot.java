package com.minecraftcitiesnetwork.prettymap.players;

import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where a player is, in tenths of a block, and which way they look, from 0 to 359 degrees.
 *
 * @param feet the way from the pillow to their feet while they sleep in a bed, also in degrees, and otherwise null
 * @param face the key of their face, empty when there is none (yet), null when the map shows no faces
 */
record Spot(@NotNull UUID id, @NotNull String name, @Nullable String face, int x, int y, int z, int turn,
            @Nullable Integer feet, @NotNull Doing doing) {

    private static final int TENTHS = 10;
    private static final int CIRCLE = 360;

    static @NotNull Spot of(@NotNull UUID id, @NotNull String name, @Nullable String face, double x, double y, double z,
                            float turn, @NotNull Doing doing) {
        return new Spot(id, name, face, tenths(x), tenths(y), tenths(z), degrees(turn), null, doing);
    }

    /** The same player in a bed. */
    @NotNull Spot lying(float feet) {
        return new Spot(this.id, this.name, this.face, this.x, this.y, this.z, this.turn, degrees(feet), this.doing);
    }

    /** Of who wants to be only a pin. @param top the height of the ground or roof there, not of trees, as theirs would tell that they fly */
    static @NotNull Spot pin(@NotNull UUID id, @NotNull String name, @Nullable String face, double x, double top, double z) {
        return of(id, name, face, x, top, z, 0, Doing.UNTOLD);
    }

    private static int degrees(float turn) {
        return Math.floorMod(Math.round(turn), CIRCLE);
    }

    private static int tenths(double blocks) {
        return (int) Math.round(blocks * TENTHS);
    }

    /** Which way pages show them. Whoever lies in a bed may look anywhere, so the bed says how they lie. */
    int shownTurn() {
        return this.feet == null ? this.turn : this.feet;
    }

    /** Whether pages would show them in the same place, holding themselves in the same way. */
    boolean isSamePlace(@NotNull Spot other) {
        return this.x == other.x && this.y == other.y && this.z == other.z
                && shownTurn() == other.shownTurn() && this.doing == other.doing;
    }

    /** Whether pages would show the same name and face. */
    boolean isSamePlayer(@NotNull Spot other) {
        return this.id.equals(other.id) && this.name.equals(other.name)
                && Objects.equals(this.face, other.face);
    }
}
