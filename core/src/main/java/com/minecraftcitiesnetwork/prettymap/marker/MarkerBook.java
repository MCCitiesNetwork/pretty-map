package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Takes in what plugins do to their layers. It only notes what was touched, so that a plugin never waits; what became
 * of it is worked out by {@link MarkerNews}, which empties the notes once a second.
 */
public final class MarkerBook {

    private final Map<String, NotedLayer> layers = new LinkedHashMap<>();
    /** Whether anything was touched since the notes were last taken. */
    private volatile boolean isTouched;

    /** Returns the layer with this id, and makes it when there is none. */
    public @NotNull MarkerLayer layer(@NotNull String id, @NotNull String name) {
        return noted(id, name);
    }

    synchronized @NotNull NotedLayer noted(@NotNull String id, @NotNull String name) {
        NotedLayer layer = this.layers.get(id);
        if (layer == null) {
            layer = new NotedLayer(this, id, name);
            this.layers.put(id, layer);
            touch();
        } else {
            layer.setName(name);
        }
        return layer;
    }

    /** The names of all layers there are, by their ids. */
    public synchronized @NotNull Map<String, String> names() {
        Map<String, String> names = new TreeMap<>();
        this.layers.forEach((id, layer) -> names.put(id, layer.name()));
        return names;
    }

    /** Removes all layers whose id fits. */
    public synchronized void deleteLayers(@NotNull Predicate<String> ids) {
        if (this.layers.keySet().removeIf(ids)) {
            touch();
        }
    }

    synchronized void delete(@NotNull NotedLayer layer) {
        if (this.layers.remove(layer.id(), layer)) {
            touch();
        }
    }

    void touch() {
        this.isTouched = true;
    }

    /** What was noted about every layer there is. Null when nothing was touched since the last time. */
    synchronized @Nullable List<NotedLayer.Notes> takeNotes() {
        if (!this.isTouched) {
            return null;
        }
        this.isTouched = false;
        List<NotedLayer.Notes> notes = new ArrayList<>();
        for (NotedLayer layer : this.layers.values()) {
            notes.add(layer.takeNotes());
        }
        return notes;
    }
}
