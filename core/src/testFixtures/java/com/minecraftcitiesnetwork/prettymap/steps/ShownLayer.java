package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import java.util.HashMap;
import java.util.Map;
import net.kyori.adventure.key.Keyed;

/** A layer that is not on any map, for tests. It knows what it shows, and how often something was changed there. For any thread. */
public final class ShownLayer implements MarkerLayer {

    private final Map<String, Map<String, Marker>> shown = new HashMap<>();
    private int changes;
    private boolean isBroken;

    /** What shows in a world, by id. */
    public synchronized Map<String, Marker> in(Keyed world) {
        return Map.copyOf(this.shown.getOrDefault(world.key().asString(), Map.of()));
    }

    /** How often a marker was put or removed since somebody asked. */
    public synchronized int takeChanges() {
        int since = this.changes;
        this.changes = 0;
        return since;
    }

    /** Whoever puts a marker into a broken one fails. */
    public synchronized void setBroken(boolean isBroken) {
        this.isBroken = isBroken;
    }

    @Override
    public synchronized void put(Keyed world, String id, Marker marker) {
        if (this.isBroken) {
            throw new IllegalStateException("The layer is broken");
        }
        this.changes++;
        this.shown.computeIfAbsent(world.key().asString(), any -> new HashMap<>()).put(id, marker);
    }

    @Override
    public synchronized void remove(Keyed world, String id) {
        this.changes++;
        this.shown.getOrDefault(world.key().asString(), new HashMap<>()).remove(id);
    }

    @Override
    public synchronized void replaceAll(Keyed world, Map<String, Marker> markers) {
        this.changes++;
        this.shown.put(world.key().asString(), new HashMap<>(markers));
    }

    @Override
    public void setName(String name) {
    }

    @Override
    public void setOrder(int order) {
    }

    @Override
    public void setShownAtFirst(boolean isShown) {
    }

    @Override
    public synchronized void delete() {
        this.shown.clear();
    }
}
