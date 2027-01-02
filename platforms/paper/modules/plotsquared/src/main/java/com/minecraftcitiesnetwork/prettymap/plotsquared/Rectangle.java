package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Land from one block to another. The east and the south are where the next blocks begin. */
record Rectangle(int west, int north, int east, int south) {

    /** How far its farthest block is from the middle of the world, as PlotSquared counts it for its border. */
    int reach() {
        return Math.max(Math.max(Math.abs(this.west), Math.abs(this.north)), Math.max(Math.abs(this.east - 1), Math.abs(this.south - 1)));
    }

    long area() {
        return (long) (this.east - this.west) * (this.south - this.north);
    }

    @NotNull List<Shape.Corner> corners() {
        return List.of(new Shape.Corner(this.west, this.north), new Shape.Corner(this.east, this.north),
                new Shape.Corner(this.east, this.south), new Shape.Corner(this.west, this.south));
    }

    @NotNull Shape.Corner middle() {
        return new Shape.Corner((this.west + this.east) / 2.0, (this.north + this.south) / 2.0);
    }
}
