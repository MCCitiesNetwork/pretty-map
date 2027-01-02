package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape.Corner;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.popcraft.chunky.platform.util.Vector2;
import org.popcraft.chunky.shape.AbstractEllipse;
import org.popcraft.chunky.shape.AbstractPolygon;
import org.popcraft.chunky.shape.Shape;

/** What a border looks like: a line on the ground, and nothing over the land inside. */
record BorderStyle(@NotNull String label, int colour, int width) {

    private static final Pattern COLOUR = Pattern.compile("[0-9A-Fa-f]{6}");
    private static final int RED = 0xFF0000;
    /** With so many corners a circle of 10,000 blocks is off by less than half a block. */
    private static final int ROUND = 720;

    /** Takes ChunkyBorder's settings, with its own defaults for what makes no sense. */
    static @NotNull BorderStyle of(@Nullable String label, @Nullable String colour, int width) {
        return new BorderStyle(label == null || label.isBlank() ? "World Border" : label,
                colour != null && COLOUR.matcher(colour).matches() ? Integer.parseInt(colour, 16) : RED,
                Math.max(1, width));
    }

    /** Empty for a form that only another plugin knows. */
    @NotNull Optional<Marker> marker(@NotNull Shape border) {
        List<Corner> corners = switch (border) {
            case AbstractPolygon polygon -> polygon.points().stream().map(BorderStyle::corner).toList();
            case AbstractEllipse ellipse -> ring(ellipse.center(), ellipse.radii());
            default -> List.of();
        };
        return corners.isEmpty() ? Optional.empty() : Optional.of(Marker.ground(corners).label(this.label)
                .colour(this.colour).width(this.width).fill(this.colour, 0).build());
    }

    private static @NotNull List<Corner> ring(@NotNull Vector2 middle, @NotNull Vector2 radii) {
        return IntStream.range(0, ROUND).mapToObj(i -> {
            double turn = 2 * Math.PI * i / ROUND;
            return corner(Vector2.of(middle.getX() + Math.cos(turn) * radii.getX(),
                    middle.getZ() + Math.sin(turn) * radii.getZ()));
        }).toList();
    }

    /** A border can lie farther out than any place in a world. */
    private static @NotNull Corner corner(@NotNull Vector2 at) {
        return new Corner(within(at.getX()), within(at.getZ()));
    }

    private static double within(double value) {
        int farthest = com.minecraftcitiesnetwork.prettymap.api.Shape.FARTHEST;
        return Math.clamp(value, -farthest, farthest);
    }
}
