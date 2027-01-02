package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.api.Shape.Corner;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.popcraft.chunky.Selection;
import org.popcraft.chunky.shape.ShapeFactory;

class BorderStyleTest {

    private static final BorderStyle STYLE = BorderStyle.of("Edge", "00ff00", 3);

    private static @NotNull Marker marker(@NotNull String shape, double radius) {
        return STYLE.marker(ShapeFactory.getShape(Selection.builder(null, null).shape(shape).center(100, -50)
                .radiusX(radius).radiusZ(radius / 2).build(), false)).orElseThrow();
    }

    private static @NotNull List<Corner> corners(@NotNull Marker marker) {
        return ((Shape.Ground) marker.shape()).corners();
    }

    @Test
    void aRectangleHasItsFourCornersAndCoversNothing() {
        Marker marker = marker("rectangle", 1000);
        Assertions.assertEquals(4, corners(marker).size());
        Assertions.assertTrue(corners(marker).contains(new Corner(1100, 450)));
        Assertions.assertTrue(corners(marker).contains(new Corner(-900, -550)));
        Assertions.assertEquals(0, marker.fillOpacity());
        Assertions.assertEquals(0x00FF00, marker.colour());
        Assertions.assertEquals("Edge", marker.label());
    }

    @Test
    void anEllipseIsRound() {
        for (Corner corner : corners(marker("ellipse", 1000))) {
            Assertions.assertEquals(1, Math.hypot((corner.x() - 100) / 1000, (corner.z() + 50) / 500), 1e-9);
        }
    }

    @Test
    void everyOtherShapeWorks() {
        for (String shape : List.of("square", "circle", "triangle", "diamond", "pentagon", "hexagon", "star")) {
            Assertions.assertTrue(corners(marker(shape, 1000)).size() >= 3, shape);
        }
    }

    @Test
    void aBorderBeyondTheWorldEndsWithIt() {
        Assertions.assertTrue(corners(marker("square", 4e7)).stream().allMatch(corner -> Math.abs(corner.x()) <= 3e7));
    }

    @Test
    void settingsThatMakeNoSenseBecomeTheDefaults() {
        Assertions.assertEquals(new BorderStyle("World Border", 0xFF0000, 1), BorderStyle.of("", "red", 0));
    }
}
