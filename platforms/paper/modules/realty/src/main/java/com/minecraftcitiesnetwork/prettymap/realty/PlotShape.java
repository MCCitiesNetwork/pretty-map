package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedPolygonalRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The form of a plot on the map. */
final class PlotShape {

    private PlotShape() {
    }

    /** Null for a region without a form of its own. @param walls plots higher than this lie flat on the ground */
    static @Nullable Marker.Builder of(@NotNull ProtectedRegion region, int walls) {
        BlockVector3 low = region.getMinimumPoint();
        BlockVector3 high = region.getMaximumPoint();
        boolean isLand = high.y() - low.y() > walls;
        if (region instanceof ProtectedPolygonalRegion) {
            // Corners are blocks that belong to the plot, so its edge runs through their middles
            List<Shape.Corner> corners = region.getPoints().stream()
                    .map(point -> new Shape.Corner(point.x() + .5, point.z() + .5)).toList();
            return isLand ? Marker.ground(corners) : Marker.area(corners, low.y(), high.y() + 1.0);
        }
        if (!(region instanceof ProtectedCuboidRegion)) {
            return null;
        }
        return isLand ? Marker.ground(List.of(new Shape.Corner(low.x(), low.z()), new Shape.Corner(high.x() + 1.0, low.z()),
                new Shape.Corner(high.x() + 1.0, high.z() + 1.0), new Shape.Corner(low.x(), high.z() + 1.0)))
                : Marker.box(low.x(), low.y(), low.z(), high.x(), high.y(), high.z());
    }
}
