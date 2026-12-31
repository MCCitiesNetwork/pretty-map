package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.Arrays;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * How a world looks when somebody opens it.
 *
 * @param x      the place in the middle of the window. Null for the middle of the world
 * @param blocks how many blocks fit across the shorter side of the window. 0 for the whole world
 * @param turn   which way is up in the window, in degrees: 90 for the east
 */
@ConfigSerializable
public record StartSettings(
        @Setting("x") @Nullable Integer x,
        @Setting("z") @Nullable Integer z,
        @Setting("blocks") int blocks,
        @Setting("view") @Nullable String view,
        @Setting("turn") int turn
) {

    /** What stands there when nothing is said: all of the world, from straight above. */
    public static final StartSettings WHOLE_WORLD = new StartSettings(null, null, 0, null, 0);

    private static final String FREE_FLIGHT = "free-flight";
    private static final int AROUND = 360;

    public StartSettings {
        blocks = Math.max(0, blocks);
        view = view == null ? "flat" : view.strip().toLowerCase(Locale.ROOT);
        turn = Math.floorMod(turn, AROUND);
    }

    /** With north on top. */
    public StartSettings(@Nullable Integer x, @Nullable Integer z, int blocks, @Nullable String view) {
        this(x, z, blocks, view, 0);
    }

    /** How far the camera leans, in degrees. The same as with the buttons of the page. */
    public int pitch() {
        return switch (this.view) {
            case "angled" -> 48;
            case "3d", FREE_FLIGHT -> 72;
            default -> 0;
        };
    }

    /** Whether visitors fly freely at first. They take off from where the camera would be in 3D. */
    public boolean isFlying() {
        return FREE_FLIGHT.equals(this.view);
    }

    /** x, z, blocks and pitch, as the page takes them, and the turn when there is one. */
    public int @NotNull [] numbers(@NotNull WorldSettings world) {
        int[] numbers = {this.x == null ? world.middleX() : this.x, this.z == null ? world.middleZ() : this.z,
                this.blocks == 0 ? 2 * Math.max(world.radius(), world.radiusZ()) : this.blocks, pitch(), this.turn};
        return this.turn == 0 ? Arrays.copyOf(numbers, numbers.length - 1) : numbers;
    }
}
