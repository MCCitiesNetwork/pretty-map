package com.minecraftcitiesnetwork.prettymap.build;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * How far drawing is.
 *
 * @param worlds     all that are open
 * @param millisLeft how long new land will probably still take, or below zero when nobody knows
 */
public record Progress(@NotNull List<World> worlds, long millisLeft) {

    static final Progress NONE = new Progress(List.of(), Forecast.UNKNOWN);

    /**
     * One world, in patches.
     *
     * @param all        what its map has when it is finished
     * @param left       what still has to be drawn. It says nothing before hasCounted
     * @param broken     what could not be drawn and is left out
     * @param hasCounted whether it is known by now what is left
     */
    public record World(@NotNull String id, int all, int left, int broken, boolean hasCounted) {

        /** How much is drawn, in percent. 100 only when nothing is left. */
        public int percent() {
            return this.left <= 0 || this.all <= 0 ? 100 : (int) Math.clamp((this.all - this.left) * 100L / this.all, 0, 99);
        }
    }
}
