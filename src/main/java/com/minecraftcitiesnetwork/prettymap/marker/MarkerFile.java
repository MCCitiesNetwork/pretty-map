package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** The markers of an owner without a plugin, in markers.yml. Written once when there is none, and then only read. */
public final class MarkerFile {

    /** Goes before the ids of these layers. No plugin can have this name. */
    private static final String OWNER = ":";
    private static final String FILE = "markers.yml";

    private record Layer(@NotNull String id, @NotNull String name, int order, boolean isShown,
                         @NotNull Map<Key, Map<String, Marker>> markers) {
    }

    private final Path file;
    private final MarkerBook book;

    public MarkerFile(@NotNull Path folder, @NotNull MarkerBook book) {
        this.file = folder.resolve(FILE);
        this.book = book;
    }

    /**
     * Reads what should be on the map. Showing it also removes what no longer stands in the file.
     *
     * @param worlds finds a world by its name
     */
    public @NotNull Reading read(@NotNull Function<String, Key> worlds) throws IOException {
        if (Files.notExists(this.file)) {
            try (InputStream bundled = MarkerFile.class.getResourceAsStream("/settings/" + FILE)) {
                if (bundled == null) {
                    throw new IOException("There is no " + FILE + " in the plugin");
                }
                Files.copy(bundled, this.file);
            }
        }
        ConfigurationNode layers = YamlConfigurationLoader.builder().path(this.file).build().load().node("layers");
        List<String> problems = new ArrayList<>();
        List<Layer> found = new ArrayList<>();
        for (ConfigurationNode layer : layers.childrenMap().values()) {
            found.add(new Layer(OWNER + layer.key(), layer.node("name").getString(String.valueOf(layer.key())),
                    layer.node("order").getInt(), layer.node("shown").getBoolean(true),
                    readMarkers(layer, worlds, problems)));
        }
        return new Reading(problems, () -> show(found));
    }

    private void show(@NotNull List<Layer> found) {
        Set<String> there = new HashSet<>();
        for (Layer one : found) {
            there.add(one.id);
            NotedLayer layer = this.book.noted(one.id, one.name);
            layer.setOrder(one.order);
            layer.setShownAtFirst(one.isShown);
            layer.replaceEverywhere(one.markers);
        }
        this.book.deleteLayers(id -> id.startsWith(OWNER) && !there.contains(id));
    }

    private static @NotNull Map<Key, Map<String, Marker>> readMarkers(@NotNull ConfigurationNode from,
            @NotNull Function<String, Key> worlds, @NotNull List<String> problems) {
        Map<Key, Map<String, Marker>> all = new HashMap<>();
        for (ConfigurationNode one : from.node("markers").childrenMap().values()) {
            try {
                String name = one.node("world").getString("");
                Key world = worlds.apply(name);
                if (world == null) {
                    throw new IllegalArgumentException("there is no world named \"" + name + "\"");
                }
                all.computeIfAbsent(world, key -> new HashMap<>()).put(
                        NotedLayer.checkId(String.valueOf(one.key())), marker(one));
            } catch (IllegalArgumentException | SerializationException ex) {
                problems.add(from.key() + ", " + one.key() + ": " + ex.getMessage());
            }
        }
        return all;
    }

    private static @NotNull Marker marker(@NotNull ConfigurationNode from) throws SerializationException {
        Marker.Builder marker = shape(from).label(text(from, "label")).detail(text(from, "detail"))
                .icon(text(from, "icon"));
        if (!from.node("hole").virtual()) {
            marker.hole(corners(from.node("hole")));
        }
        if (!from.node("colour").virtual()) {
            marker.colour(colour(from.node("colour")));
        }
        if (!from.node("fill").virtual() || !from.node("opacity").virtual()) {
            ConfigurationNode fill = from.node("fill").virtual() ? from.node("colour") : from.node("fill");
            marker.fill(fill.virtual() ? marker.build().colour() : colour(fill),
                    from.node("opacity").getDouble(marker.build().fillOpacity()));
        }
        Marker usual = marker.build();
        return marker.width(from.node("width").getDouble(usual.width())).size(from.node("size").getDouble(usual.size()))
                .importance(from.node("importance").getInt())
                .distance(from.node("nearest").getDouble(), from.node("farthest").getDouble(usual.farthest())).build();
    }

    private static @NotNull String text(@NotNull ConfigurationNode from, @NotNull String key) {
        return from.node(key).getString("").strip();
    }

    private static @NotNull Marker.Builder shape(@NotNull ConfigurationNode from) throws SerializationException {
        if (!from.node("point").virtual()) {
            double[] at = numbers(from.node("point"), 3);
            return Marker.point(at[0], at[1], at[2]);
        }
        if (!from.node("line").virtual()) {
            List<Shape.Point> points = new ArrayList<>();
            for (ConfigurationNode one : from.node("line").childrenList()) {
                double[] at = numbers(one, 3);
                points.add(new Shape.Point(at[0], at[1], at[2]));
            }
            return Marker.line(points);
        }
        if (from.node("area").virtual() && from.node("circle").virtual()) {
            throw new IllegalArgumentException("it needs a point, a line, an area or a circle");
        }
        if (from.node("heights").virtual() && !from.node("area").virtual()) {
            return Marker.ground(corners(from.node("area")));
        }
        double[] heights = from.node("heights").isList() ? numbers(from.node("heights"), 2)
                : new double[] {height(from), height(from)};
        if (!from.node("circle").virtual()) {
            double[] circle = numbers(from.node("circle"), 3);
            return Marker.circle(circle[0], circle[1], circle[2], heights[0], heights[1]);
        }
        return Marker.area(corners(from.node("area")), heights[0], heights[1]);
    }

    private static double height(@NotNull ConfigurationNode from) throws SerializationException {
        return numbers(from.node("heights"), 1)[0];
    }

    private static @NotNull List<Shape.Corner> corners(@NotNull ConfigurationNode from) throws SerializationException {
        List<Shape.Corner> corners = new ArrayList<>();
        for (ConfigurationNode one : from.childrenList()) {
            double[] at = numbers(one, 2);
            corners.add(new Shape.Corner(at[0], at[1]));
        }
        return corners;
    }

    private static double @NotNull [] numbers(@NotNull ConfigurationNode from, int count)
            throws SerializationException {
        List<Double> numbers = from.getList(Double.class, List.of());
        if (numbers.size() != count) {
            throw new IllegalArgumentException("\"" + from.key() + "\" needs " + count
                    + (count == 1 ? " number" : " numbers"));
        }
        return numbers.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static int colour(@NotNull ConfigurationNode from) {
        String text = from.getString("");
        if (!text.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException("a colour looks like \"#2f7de1\", in quotes");
        }
        return Integer.parseInt(text.substring(1), 16);
    }
}
