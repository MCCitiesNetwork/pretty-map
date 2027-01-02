package com.minecraftcitiesnetwork.prettymap.marker;

import com.google.gson.stream.JsonWriter;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.LayerSettings;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows which markers pages have, and tells them what is different. Runs once a second on a thread of its own. Each
 * world has a version that goes up with every change: pages load everything once and follow the changes from there.
 */
public final class MarkerNews implements Runnable {

    /** Above so many markers in one change it is quicker for pages to load everything anew, as that comes packed. */
    private static final int MOST_AT_ONCE = 1_000;

    /** A layer that is hidden at first comes along all the same when it has no more markers than this. */
    private static final int FEW = 100;
    /** So many letters go to the packer together. */
    private static final int AT_ONCE = 8192;

    /** A layer as pages know it, with its markers by world and id. */
    private static final class Known {

        private NotedLayer layer;
        /** As its plugin made it. */
        private NotedLayer.Head own;
        /** As pages see it. Null when they must not know of it. */
        private NotedLayer.Head head;
        private final Map<String, Map<String, Marker>> worlds = new HashMap<>();
    }

    /** What is different about a layer in one world. */
    private record Difference(@NotNull NotedLayer.Head head, @NotNull Map<String, Marker> put,
                              @NotNull Set<String> gone) {
    }

    /** What is different in one world. */
    private static final class Change {

        private final Set<String> goneLayers = new HashSet<>();
        private final List<Difference> layers = new ArrayList<>();
    }

    private static final class World {

        private long version;
        private LiveFeed feed;
        /** What pages load at first, or null when it has to be written anew. */
        private byte[] all;
        /** Single layers as pages load them, by their ids. Those that changed are missing. */
        private final Map<String, byte[]> layers = new HashMap<>();
    }

    private final MarkerBook book;
    private final Logger logger;
    private final Map<String, Known> layers = new LinkedHashMap<>();
    private final Map<String, World> worlds = new HashMap<>();
    /** Later than any version from before a restart, so that no page takes old markers for new ones. */
    private final long firstVersion = System.currentTimeMillis();
    /** What the owner wants of layers, by their ids, and what of that pages know already. */
    private volatile Map<String, LayerSettings> wanted = Map.of();
    private Map<String, LayerSettings> followed = Map.of();
    private boolean isClosed;

    public MarkerNews(@NotNull MarkerBook book, @NotNull Logger logger) {
        this.book = book;
        this.logger = logger;
    }

    /** From now on layers look like this, or are not there for anybody. Pages hear of it with the next look at the markers. */
    public void showLayers(@NotNull Map<String, LayerSettings> layers) {
        this.wanted = Map.copyOf(layers);
    }

    /** Before anything is given out, or somebody could still get what was just hidden. */
    private void followSettings() throws IOException {
        if (!this.followed.equals(this.wanted)) {
            compareAll(this.layers.values().stream().map(known ->
                    new NotedLayer.Notes(known.layer, known.own, Set.of(), Map.of())).toList(), new TreeMap<>());
        }
    }

    private @NotNull World world(@NotNull String id) {
        return this.worlds.computeIfAbsent(id, key -> new World());
    }

    /** From now on the pages of this world hear about its markers. */
    public synchronized void open(@NotNull String worldId, @NotNull LiveFeed feed) {
        if (this.isClosed) {
            return;
        }
        World world = world(worldId);
        world.feed = feed;
        feed.sendMarkers(newVersion(world.version), newVersion(world.version));
    }

    /** Lets go of all markers and feeds for good, as whoever holds this may stay for as long as the server runs. */
    public synchronized void close() {
        this.isClosed = true;
        this.layers.clear();
        this.worlds.clear();
    }

    /** All layers of a world, as packed JSON. Large ones that are hidden at first come without their markers. */
    public synchronized byte @NotNull [] all(@NotNull String worldId) throws IOException {
        followSettings();
        World world = this.worlds.getOrDefault(worldId, new World());
        if (world.all == null) {
            Change everything = new Change();
            for (Known known : this.layers.values()) {
                Map<String, Marker> markers = known.worlds.getOrDefault(worldId, Map.of());
                if (known.head != null && !markers.isEmpty()) {
                    boolean isLeftOut = !known.head.isShown() && markers.size() > FEW;
                    everything.layers.add(new Difference(known.head, isLeftOut ? Map.of() : markers, Set.of()));
                }
            }
            world.all = pack(worldId, world, everything);
        }
        return world.all;
    }

    /** One layer of a world with all its markers, as packed JSON. */
    public synchronized byte @NotNull [] layer(@NotNull String worldId, @NotNull String layerId) throws IOException {
        followSettings();
        World world = this.worlds.getOrDefault(worldId, new World());
        Known known = this.layers.get(layerId);
        Change whole = new Change();
        if (known == null || known.head == null || !known.worlds.containsKey(worldId)) {
            // Not kept, or anybody could fill the memory with names
            whole.goneLayers.add(layerId);
            return pack(worldId, world, whole);
        }
        byte[] packed = world.layers.get(layerId);
        if (packed == null) {
            whole.layers.add(new Difference(known.head, known.worlds.get(worldId), Set.of()));
            packed = pack(worldId, world, whole);
            world.layers.put(layerId, packed);
        }
        return packed;
    }

    private byte @NotNull [] pack(@NotNull String worldId, @NotNull World world, @NotNull Change change) throws IOException {
        // Straight into the packer, as a large layer has many megabytes. Without a size the buffer grows by a letter at a time on virtual threads
        return Pack.zip(out -> write(new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), AT_ONCE), worldId, 0, world.version, change));
    }

    @Override
    public void run() {
        try {
            List<NotedLayer.Notes> notes = this.book.takeNotes();
            synchronized (this) {
                if (this.isClosed) {
                    return;
                }
                if (notes == null) {
                    followSettings();
                } else {
                    tell(notes);
                }
            }
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.SEVERE, "Could not send a change of the markers to open pages.", ex);
        }
    }

    /** @param notes about every layer there is */
    private void tell(@NotNull List<NotedLayer.Notes> notes) throws IOException {
        Set<NotedLayer> there = new HashSet<>();
        notes.forEach(note -> there.add(note.layer()));
        Map<String, Change> changes = new TreeMap<>();
        this.layers.values().removeIf(known -> {
            boolean isGone = !there.contains(known.layer);
            if (isGone && known.head != null) {
                known.worlds.keySet().forEach(world -> change(changes, world).goneLayers.add(known.head.id()));
            }
            return isGone;
        });
        compareAll(notes, changes);
    }

    private void compareAll(@NotNull List<NotedLayer.Notes> notes, @NotNull Map<String, Change> changes) throws IOException {
        this.followed = this.wanted;
        for (NotedLayer.Notes note : notes) {
            compare(note, changes);
        }
        for (Map.Entry<String, Change> entry : changes.entrySet()) {
            World world = world(entry.getKey());
            long before = world.version;
            world.version = Math.max(this.firstVersion, before + 1);
            world.all = null;
            world.layers.keySet().removeAll(entry.getValue().goneLayers);
            entry.getValue().layers.forEach(layer -> world.layers.remove(layer.head.id()));
            if (world.feed != null) {
                int size = entry.getValue().layers.stream().mapToInt(layer -> layer.put.size()).sum();
                world.feed.sendMarkers(newVersion(world.version), size > MOST_AT_ONCE || !world.feed.isWatched() ? newVersion(world.version)
                        : json(entry.getKey(), before, world.version, entry.getValue()));
            }
        }
    }

    private static @NotNull Change change(@NotNull Map<String, Change> changes, @NotNull String world) {
        return changes.computeIfAbsent(world, id -> new Change());
    }

    /** Takes over what was noted about a layer, and finds out what of it is really different. */
    private void compare(@NotNull NotedLayer.Notes notes, @NotNull Map<String, Change> changes) {
        Known known = this.layers.computeIfAbsent(notes.head().id(), id -> new Known());
        known.layer = notes.layer();
        known.own = notes.head();
        NotedLayer.Head before = known.head;
        Set<String> worldsBefore = Set.copyOf(known.worlds.keySet());
        known.head = asWanted(known.own);
        Map<String, Difference> differences = new HashMap<>();
        for (String world : notes.emptied() == null ? known.worlds.keySet() : notes.emptied()) {
            Map<String, Marker> markers = known.worlds.getOrDefault(world, Map.of());
            for (String id : List.copyOf(markers.keySet())) {
                if (!notes.touched().containsKey(new NotedLayer.Place(world, id))) {
                    markers.remove(id);
                    difference(differences, world, known).gone.add(id);
                }
            }
        }
        notes.touched().forEach((place, marker) -> {
            Map<String, Marker> markers = known.worlds.computeIfAbsent(place.world(), id -> new LinkedHashMap<>());
            Marker last = marker == null ? markers.remove(place.id()) : markers.put(place.id(), marker);
            if (marker != null && !Objects.equals(last, marker)) {
                difference(differences, place.world(), known).put.put(place.id(), marker);
            } else if (marker == null && last != null) {
                difference(differences, place.world(), known).gone.add(place.id());
            }
        });
        known.worlds.values().removeIf(Map::isEmpty);
        if (known.head == null) {
            // Its markers stay here, as plugins bring them only once
            if (before != null) {
                worldsBefore.forEach(world -> change(changes, world).goneLayers.add(before.id()));
            }
            return;
        }
        if (before == null) {
            differences.clear();
            known.worlds.forEach((world, markers) -> difference(differences, world, known).put.putAll(markers));
        } else if (!known.head.equals(before)) {
            known.worlds.keySet().forEach(world -> difference(differences, world, known));
        }
        differences.forEach((world, difference) -> change(changes, world).layers.add(difference));
    }

    /** Null when nobody may see it. */
    private @Nullable NotedLayer.Head asWanted(@NotNull NotedLayer.Head own) {
        LayerSettings wish = this.followed.getOrDefault(own.id(), LayerSettings.NONE);
        return wish.isNever() ? null : new NotedLayer.Head(own.id(), NotedLayer.shorten(wish.nameOr(own.name())),
                wish.orderOr(own.order()), wish.isShownAtFirst(own.isShown()), own.areNamesShown());
    }

    private static @NotNull Difference difference(@NotNull Map<String, Difference> differences, @NotNull String world,
                                                  @NotNull Known known) {
        return differences.computeIfAbsent(world, id -> new Difference(known.head, new LinkedHashMap<>(),
                new HashSet<>()));
    }

    /** Only says that there is something new. The page loads everything unless it has this version. */
    private static @NotNull String newVersion(long version) {
        return "{\"to\":" + version + "}";
    }

    private @NotNull String json(@NotNull String worldId, long from, long to, @NotNull Change change) throws IOException {
        StringWriter text = new StringWriter();
        write(text, worldId, from, to, change);
        return text.toString();
    }

    /** Closes the text as well. */
    private void write(@NotNull Writer text, @NotNull String worldId, long from, long to, @NotNull Change change) throws IOException {
        try (JsonWriter json = new JsonWriter(text)) {
            json.beginObject().name("from").value(from).name("to").value(to);
            json.name("goneLayers").beginArray();
            for (String layer : change.goneLayers) {
                json.value(layer);
            }
            json.endArray().name("layers").beginArray();
            for (Difference layer : change.layers) {
                json.beginObject().name("id").value(layer.head.id()).name("name").value(layer.head.name());
                json.name("order").value(layer.head.order()).name("shown").value(layer.head.isShown());
                if (layer.head.areNamesShown()) {
                    json.name("names").value(true);
                }
                json.name("count").value(this.layers.get(layer.head.id()).worlds.getOrDefault(worldId, Map.of()).size());
                json.name("gone").beginArray();
                for (String id : layer.gone) {
                    json.value(id);
                }
                json.endArray().name("put").beginArray();
                for (Map.Entry<String, Marker> marker : layer.put.entrySet()) {
                    MarkerJson.write(json, marker.getKey(), marker.getValue());
                }
                json.endArray().endObject();
            }
            json.endArray().endObject();
        }
    }
}
