package com.minecraftcitiesnetwork.prettymap.plotsquared;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What PlotSquared knows of one plot, as it was at one moment.
 *
 * @param x          the first number of its id
 * @param y          the second one
 * @param merged     the sides on which it is merged with the next plot, out of {@link #NORTH} and the others
 * @param owner      null when it belongs to the server
 * @param claimed    when, in milliseconds
 * @param price      0 when it is not for sale
 * @param done       when its owner said that it is finished, in seconds. 0 when they did not
 * @param hidesInfo  whether the game does not tell strangers about it either
 * @param canVisit   whether strangers may go there
 * @param rating     null when nobody has rated it
 */
record PlotFacts(int x, int y, @NotNull Rectangle land, int merged, @Nullable UUID owner, @NotNull String alias, long claimed,
                 @NotNull List<UUID> trusted, @NotNull List<UUID> members, @NotNull List<UUID> denied, double price, long done,
                 @NotNull String description, @NotNull String cluster, boolean hidesInfo, boolean canVisit, @Nullable Rating rating) {

    static final int NORTH = 1;
    static final int EAST = 2;
    static final int SOUTH = 4;
    static final int WEST = 8;

    /**
     * @param most    the best that there is
     * @param isShare whether people only say whether they like a plot, and the average is the share of those who do
     */
    record Rating(double average, int most, boolean isShare) {
    }

    @NotNull String id() {
        return this.x + ";" + this.y;
    }

    boolean isMerged(int side) {
        return (this.merged & side) != 0;
    }
}
