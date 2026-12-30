package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.key.Keyed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A layer as plugins see it. Keeps only what was done to it since its notes were last taken. */
final class NotedLayer implements MarkerLayer {

    private static final int LONGEST_NAME = 60;
    private static final int LONGEST_ID = 128;

    /** @param world the name of its world on the map */
    record Place(@NotNull String world, @NotNull String id) {
    }

    /** What stands in the page's list. */
    record Head(@NotNull String id, @NotNull String name, int order, boolean isShown, boolean areNamesShown) {
    }

    /**
     * What was done to a layer.
     *
     * @param layer   which one. Another layer with the same id is a new one
     * @param emptied worlds whose markers are all gone, but for those in {@code touched}. Null stands for every world
     * @param touched the markers that were put, and null for those that were removed
     */
    record Notes(@NotNull NotedLayer layer, @NotNull Head head, @Nullable Set<String> emptied,
                 @NotNull Map<Place, @Nullable Marker> touched) {
    }

    private final MarkerBook book;
    private Head head;
    private Set<String> emptied = new HashSet<>();
    private boolean isEmptied;
    private Map<Place, Marker> touched = new HashMap<>();

    NotedLayer(@NotNull MarkerBook book, @NotNull String id, @NotNull String name) {
        this.book = book;
        this.head = new Head(id, shorten(name), 0, true, false);
    }

    static @NotNull String shorten(@NotNull String name) {
        return name.length() > LONGEST_NAME ? name.substring(0, LONGEST_NAME) : name;
    }

    synchronized @NotNull Notes takeNotes() {
        Notes notes = new Notes(this, this.head, this.isEmptied ? null : this.emptied, this.touched);
        this.isEmptied = false;
        this.emptied = new HashSet<>();
        this.touched = new HashMap<>();
        return notes;
    }

    synchronized @NotNull String id() {
        return this.head.id;
    }

    synchronized @NotNull String name() {
        return this.head.name;
    }

    private static @NotNull String worldId(@NotNull Keyed world) {
        Key key = world.key();
        return MapWorld.idOf(key.namespace(), key.value());
    }

    static @NotNull String checkId(@NotNull String id) {
        if (id.length() > LONGEST_ID) {
            throw new IllegalArgumentException("The id of a marker is longer than " + LONGEST_ID + " characters: " + id);
        }
        return id;
    }

    private static @NotNull Place place(@NotNull String world, @NotNull String id) {
        return new Place(world, checkId(id));
    }

    @Override
    public synchronized void setName(@NotNull String name) {
        this.head = new Head(this.head.id, shorten(name), this.head.order, this.head.isShown, this.head.areNamesShown);
        this.book.touch();
    }

    @Override
    public synchronized void setOrder(int order) {
        this.head = new Head(this.head.id, this.head.name, order, this.head.isShown, this.head.areNamesShown);
        this.book.touch();
    }

    @Override
    public synchronized void setShownAtFirst(boolean isShown) {
        this.head = new Head(this.head.id, this.head.name, this.head.order, isShown, this.head.areNamesShown);
        this.book.touch();
    }

    @Override
    public synchronized void setNamesShown(boolean areShown) {
        this.head = new Head(this.head.id, this.head.name, this.head.order, this.head.isShown, areShown);
        this.book.touch();
    }

    @Override
    public synchronized void put(@NotNull Keyed world, @NotNull String id, @NotNull Marker marker) {
        this.touched.put(place(worldId(world), id), Objects.requireNonNull(marker));
        this.book.touch();
    }

    @Override
    public synchronized void replaceAll(@NotNull Keyed world, @NotNull Map<String, Marker> markers) {
        Map<Place, Marker> all = HashMap.newHashMap(markers.size());
        String name = worldId(world);
        markers.forEach((id, marker) -> all.put(place(name, id), Objects.requireNonNull(marker)));
        this.touched.keySet().removeIf(place -> place.world.equals(name));
        this.emptied.add(name);
        this.touched.putAll(all);
        this.book.touch();
    }

    /** Makes these the only markers of the layer. */
    synchronized void replaceEverywhere(@NotNull Map<Key, Map<String, Marker>> worlds) {
        this.touched.clear();
        this.isEmptied = true;
        worlds.forEach((world, markers) -> markers.forEach((id, marker) -> put(world, id, marker)));
        this.book.touch();
    }

    @Override
    public synchronized void remove(@NotNull Keyed world, @NotNull String id) {
        this.touched.put(place(worldId(world), id), null);
        this.book.touch();
    }

    @Override
    public void delete() {
        this.book.delete(this);
    }
}
