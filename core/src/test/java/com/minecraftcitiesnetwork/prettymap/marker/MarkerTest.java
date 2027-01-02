package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.stream.JsonWriter;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MarkerTest {

    private static final List<Shape.Corner> SQUARE = List.of(new Shape.Corner(0, 0), new Shape.Corner(8, 0),
            new Shape.Corner(8, 8), new Shape.Corner(0, 8));

    private static @NotNull String json(@NotNull Marker marker) throws IOException {
        StringWriter text = new StringWriter();
        MarkerJson.write(new JsonWriter(text), "m", marker);
        return text.toString();
    }

    @Test
    void whatHasItsUsualValueIsLeftOut() throws IOException {
        Assertions.assertEquals("{\"id\":\"m\",\"point\":[1.25,64,-3],\"colour\":3112417}",
                json(Marker.point(1.251, 64, -3).build()));
    }

    @Test
    void anAreaHasItsHolesAndHeights() throws IOException {
        Assertions.assertEquals("{\"id\":\"m\",\"area\":[[0,0,8,0,8,8,0,8],[0,0,8,0,8,8,0,8]],\"heights\":[60,90.5],"
                + "\"colour\":255,\"fill\":16711680,\"opacity\":0.5,\"width\":2,\"farthest\":500}",
                json(Marker.area(SQUARE, 60, 90.5).hole(SQUARE).colour(0xFF).fill(0xFF0000, .5).distance(0, 500).build()));
    }

    @Test
    void landOnTheGroundCanHaveGaps() throws IOException {
        Assertions.assertEquals("{\"id\":\"m\",\"area\":[[0,0,8,0,8,8,0,8],[0,0,8,0,8,8,0,8],[0,0,8,0,8,8,0,8]],"
                + "\"colour\":255,\"fill\":255,\"opacity\":0.25,\"width\":2}",
                json(Marker.ground(SQUARE).hole(SQUARE).hole(SQUARE).colour(0xFF).build()));
        Assertions.assertEquals(new Shape.Ground(SQUARE, List.of()), new Shape.Ground(SQUARE), "Older plugins make it like this");
        Assertions.assertThrows(IllegalStateException.class, () -> Marker.point(0, 0, 0).hole(SQUARE));
    }

    @Test
    void aBoxHoldsBothOfItsBlocks() {
        Shape.Area box = (Shape.Area) Marker.box(5, 70, 5, 3, 60, 9).build().shape();
        Assertions.assertEquals(new Shape.Corner(3, 5), box.corners().get(0));
        Assertions.assertEquals(new Shape.Corner(6, 10), box.corners().get(2));
        Assertions.assertEquals(71, box.to());
    }

    @Test
    void anAreaCanHaveManyCornersButNotEndlesslyMany() {
        List<Shape.Corner> most = IntStream.range(0, Shape.MOST_CORNERS).mapToObj(i -> new Shape.Corner(i, i % 2)).toList();
        Assertions.assertEquals(10_000, ((Shape.Ground) Marker.ground(most).build().shape()).corners().size());
        Assertions.assertEquals(10_000, ((Shape.Area) Marker.area(most, 60).build().shape()).corners().size());
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.area(most, 60).hole(SQUARE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.ground(most).hole(SQUARE));
    }

    @Test
    void nonsenseIsRefusedWhereItIsMade() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.point(Double.NaN, 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.area(SQUARE, 90, 60));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.area(SQUARE.subList(0, 2), 60));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Marker.line(List.of()));
        Assertions.assertEquals(0, Marker.point(0, 0, 0).width(Double.NaN).build().width());
        Assertions.assertEquals(100, Marker.point(0, 0, 0).label("x".repeat(500)).build().label().length());
    }

    @Test
    void textOfPlayersStaysPlain() {
        Assertions.assertEquals("\\[a\\](https://b) \\*c\\* \\\\", Marker.plain("[a](https://b) *c* \\"));
    }
}
