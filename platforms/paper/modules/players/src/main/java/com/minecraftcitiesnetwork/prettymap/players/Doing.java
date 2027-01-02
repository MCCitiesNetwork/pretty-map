package com.minecraftcitiesnetwork.prettymap.players;

import org.bukkit.entity.Pose;
import org.jetbrains.annotations.NotNull;

/** How a player gets about. Pages hear the number of it, so poses.js has the same in the same order. */
enum Doing {
    ON_FOOT, FLYING, GLIDING, RIDING,
    /** They want to be only a pin, so pages must not hear what they do. */
    UNTOLD,
    /** From here on pages of older versions show somebody who stands. */
    SNEAKING, SWIMMING, SLEEPING, CRAWLING;

    /** What the game would show of all that is true. */
    static @NotNull Doing of(boolean isSeated, boolean isGliding, boolean isFlying, boolean isInWater, @NotNull Pose pose) {
        if (isSeated) {
            return RIDING;
        }
        if (isGliding) {
            return GLIDING;
        }
        return switch (pose) {
            case SLEEPING -> SLEEPING;
            // The game has only one pose for both
            case SWIMMING -> isInWater ? SWIMMING : CRAWLING;
            // Whoever flies sneaks only to go down, and looks no different
            case SNEAKING -> isFlying ? FLYING : SNEAKING;
            default -> isFlying ? FLYING : ON_FOOT;
        };
    }

    /** Whether websites hear it as the way in which somebody is on foot, as there were no such words at first. */
    boolean isPose() {
        return this.compareTo(UNTOLD) > 0;
    }
}
