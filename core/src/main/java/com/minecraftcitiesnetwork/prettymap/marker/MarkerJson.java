package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.stream.JsonWriter;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.io.IOException;
import java.util.List;
import java.util.stream.DoubleStream;
import org.jetbrains.annotations.NotNull;

/** Writes markers down for the page. What has its usual value is left out. docs/map-format.md describes the result. */
final class MarkerJson {

    private static final double ANY_DISTANCE = 1e9;
    private static final double HUNDREDTHS = 100;

    private MarkerJson() {
    }

    static void write(@NotNull JsonWriter to, @NotNull String id, @NotNull Marker marker) throws IOException {
        to.beginObject().name("id").value(id);
        switch (marker.shape()) {
            case Shape.Point(double x, double y, double z) -> {
                numbers(to.name("point"), x, y, z);
                if (!marker.icon().isEmpty()) {
                    to.name("icon").value(marker.icon());
                }
                if (marker.size() != 1) {
                    number(to.name("size"), marker.size());
                }
                if (marker.importance() != 0) {
                    to.name("importance").value(marker.importance());
                }
            }
            case Shape.Line(List<Shape.Point> points) -> numbers(to.name("line"),
                    points.stream().flatMapToDouble(point -> DoubleStream.of(point.x(), point.y(),
                            point.z())).toArray());
            case Shape.Area area -> {
                rings(to.name("area"), area.corners(), area.holes());
                numbers(to.name("heights"), area.from(), area.to());
            }
            case Shape.Ground(List<Shape.Corner> corners, List<List<Shape.Corner>> holes) -> rings(to.name("area"), corners, holes);
            case Shape.Circle circle -> {
                numbers(to.name("circle"), circle.x(), circle.z(), circle.radius());
                numbers(to.name("heights"), circle.from(), circle.to());
            }
        }
        if (!marker.label().isEmpty()) {
            to.name("label").value(marker.label());
        }
        if (!marker.detail().isEmpty()) {
            to.name("detail").value(marker.detail());
        }
        to.name("colour").value(marker.colour());
        if (!(marker.shape() instanceof Shape.Point || marker.shape() instanceof Shape.Line)) {
            to.name("fill").value(marker.fill());
            number(to.name("opacity"), marker.fillOpacity());
        }
        if (!(marker.shape() instanceof Shape.Point)) {
            number(to.name("width"), marker.width());
        }
        if (marker.nearest() > 0) {
            number(to.name("nearest"), marker.nearest());
        }
        if (marker.farthest() < ANY_DISTANCE) {
            number(to.name("farthest"), marker.farthest());
        }
        to.endObject();
    }

    private static void rings(@NotNull JsonWriter to, @NotNull List<Shape.Corner> outline, @NotNull List<List<Shape.Corner>> holes)
            throws IOException {
        to.beginArray();
        corners(to, outline);
        for (List<Shape.Corner> hole : holes) {
            corners(to, hole);
        }
        to.endArray();
    }

    private static void corners(@NotNull JsonWriter to, @NotNull List<Shape.Corner> corners) throws IOException {
        to.beginArray();
        for (Shape.Corner corner : corners) {
            number(to, corner.x());
            number(to, corner.z());
        }
        to.endArray();
    }

    private static void numbers(@NotNull JsonWriter to, double... numbers) throws IOException {
        to.beginArray();
        for (double number : numbers) {
            number(to, number);
        }
        to.endArray();
    }

    /** To hundredths, and without a point when there is nothing after it. */
    private static void number(@NotNull JsonWriter to, double number) throws IOException {
        double rounded = Math.round(number * HUNDREDTHS) / HUNDREDTHS;
        if (rounded == Math.rint(rounded)) {
            to.value((long) rounded);
        } else {
            to.value(rounded);
        }
    }
}
