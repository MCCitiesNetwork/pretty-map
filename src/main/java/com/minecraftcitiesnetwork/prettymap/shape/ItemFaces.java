package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the faces of items in resource packs, as large as they are there. For one thread at a time. */
final class ItemFaces {

    private static final int WHITE = 0xffffff;
    /** The layers of a flat item, which the game cuts out of a sheet this thick. */
    private static final int LAYERS = 5;
    private static final double SHEET_FROM = 7.5;
    private static final double SHEET_TO = 8.5;

    private final Assets assets;
    private final ModelReader reader;
    private final ItemModels items;
    private final Map<String, Picture> pictures = new HashMap<>();

    /** @param uv where each corner lies on the picture, from 0 to 16 */
    record Quad(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv,
                        @NotNull String picture, int tint) {
    }

    ItemFaces(@NotNull Assets assets) {
        this.assets = assets;
        this.reader = new ModelReader(assets, new ShapeTable(assets));
        this.items = new ItemModels(assets);
    }

    /** What the files of the packs say of it, held as it wants to be and with its middle in the middle, in blocks. */
    @NotNull List<Quad> of(@NotNull ItemLook look) {
        List<Quad> quads = new ArrayList<>();
        for (ItemModels.Part part : this.items.of(look)) {
            if (part.drawn() == null) {
                quads.addAll(of(part, look.place()));
            }
        }
        return quads;
    }

    /** What the item is made of. */
    @NotNull List<ItemModels.Part> parts(@NotNull ItemLook look) {
        return this.items.of(look);
    }

    /** The faces of one that the files of the packs describe. */
    @NotNull List<Quad> of(@NotNull ItemModels.Part part, @NotNull String place) {
        List<Quad> quads = new ArrayList<>();
        JsonArray elements = this.reader.elements(part.model());
        Map<String, String> textures = this.reader.textures(part.model());
        if (elements.isEmpty()) {
            addSheets(textures, part.tints(), quads);
        }
        elements.forEach(element -> addElement(element.getAsJsonObject(), textures, part.tints(), quads));
        hold(quads, part.model(), place);
        return quads;
    }

    /** Turns and sizes faces that are still in sixteenths of a block. */
    void hold(@NotNull List<Quad> quads, @NotNull String model, @NotNull String place) {
        JsonObject held = held(model, place);
        for (Quad quad : quads) {
            hold(quad.corners, quad.uv, held);
        }
    }

    /** Whether light falls on it from one side when it is only a picture, as on blocks. Flat items are as bright everywhere. */
    boolean isShaded(@NotNull String model) {
        for (JsonObject one : this.reader.parents(model)) {
            if (one.has("gui_light")) {
                return !one.get("gui_light").getAsString().equals("front");
            }
        }
        return true;
    }

    /** All that faces asked for so far, by their names. */
    @NotNull Map<String, Picture> pictures() {
        return this.pictures;
    }

    private void addElement(@NotNull JsonObject element, @NotNull Map<String, String> textures,
                            @NotNull List<Integer> tints, @NotNull List<Quad> into) {
        if (!element.has("faces")) {
            return;
        }
        double[] from = ModelReader.numbers(element.getAsJsonArray("from"));
        double[] to = ModelReader.numbers(element.getAsJsonArray("to"));
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject("faces").entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            String picture = picture(ModelReader.lookUp(textures,
                    face.has("texture") ? face.get("texture").getAsString() : ""));
            int side = List.of(ModelReader.SIDES).indexOf(entry.getKey());
            if (picture == null || side < 0) {
                continue;
            }
            double[][] corners = Geometry.corners(side, from, to);
            if (element.has("rotation")) {
                ModelReader.tilt(corners, element.getAsJsonObject("rotation"));
            }
            double[] box = face.has("uv") ? ModelReader.numbers(face.getAsJsonArray("uv"))
                    : Geometry.defaultUv(side, from, to);
            int tint = face.has("tintindex") ? face.get("tintindex").getAsInt() : -1;
            into.add(new Quad(corners, Geometry.uv(box, (int) ModelReader.number(face, "rotation") / 90), picture,
                    tint >= 0 && tint < tints.size() ? tints.get(tint) : WHITE));
        }
    }

    /** Flat items, seen from both sides. The game gives them edges as well, one dot thick. */
    private void addSheets(@NotNull Map<String, String> textures, @NotNull List<Integer> tints, @NotNull List<Quad> into) {
        double[] from = {0, 0, SHEET_FROM};
        double[] to = {16, 16, SHEET_TO};
        for (int layer = 0; layer < LAYERS; layer++) {
            String picture = picture(ModelReader.lookUp(textures, "layer" + layer));
            if (picture == null) {
                continue;
            }
            int tint = layer < tints.size() ? tints.get(layer) : WHITE;
            into.add(new Quad(Geometry.corners(5, from, to), Geometry.uv(new double[] {0, 0, 16, 16}, 0), picture, tint));
            into.add(new Quad(Geometry.corners(4, from, to), Geometry.uv(new double[] {16, 0, 0, 16}, 0), picture, tint));
        }
    }

    /** Returns the name when there is such a picture, and keeps the picture. */
    @Nullable String picture(@Nullable String name) {
        if (name == null || name.isEmpty() || name.startsWith("#")) {
            return null;
        }
        if (!this.pictures.containsKey(name)) {
            Picture picture = this.assets.picture(name);
            if (picture == null) {
                return null;
            }
            this.pictures.put(name, picture);
        }
        return name;
    }

    /** How the model wants to be turned and sized when it is held like that. */
    private @Nullable JsonObject held(@NotNull String model, @NotNull String place) {
        for (JsonObject one : this.reader.parents(model)) {
            JsonObject display = one.getAsJsonObject("display");
            if (display != null && display.has(place)) {
                return display.getAsJsonObject(place);
            }
        }
        return null;
    }

    /** Puts the middle of the model into the middle of the place, in blocks, the way the game does. */
    private static void hold(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv,
                             @Nullable JsonObject held) {
        double[] none = new double[3];
        double[] move = numbers(held, "translation", 0);
        double[] turn = numbers(held, "rotation", 0);
        double[] size = numbers(held, "scale", 1);
        for (double[] corner : corners) {
            for (int i = 0; i < 3; i++) {
                corner[i] = (corner[i] / 16 - .5) * Math.clamp(size[i], -4, 4);
            }
        }
        if (size[0] * size[1] * size[2] < 0) {
            // A mirrored face would look the other way
            for (double[][] list : List.of(corners, uv)) {
                swap(list, 0, 3);
                swap(list, 1, 2);
            }
        }
        for (int axis = 2; axis >= 0; axis--) {
            Geometry.rotate(corners, axis, turn[axis], none);
        }
        for (double[] corner : corners) {
            for (int i = 0; i < 3; i++) {
                corner[i] += Math.clamp(move[i], -80, 80) / 16;
            }
        }
    }

    private static void swap(double @NotNull [] @NotNull [] list, int a, int b) {
        double[] kept = list[a];
        list[a] = list[b];
        list[b] = kept;
    }

    private static double @NotNull [] numbers(@Nullable JsonObject from, @NotNull String name, double otherwise) {
        return from != null && from.has(name) ? ModelReader.numbers(from.getAsJsonArray(name))
                : new double[] {otherwise, otherwise, otherwise};
    }
}
