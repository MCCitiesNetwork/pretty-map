package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the faces of items in resource packs, as large as they are there. For one thread at a time. */
final class ItemFaces {

    private static final int WHITE = 0xffffff;
    /** The layers of a flat item, which the game cuts out of a sheet this thick. */
    private static final int LAYERS = 5;
    private static final double SHEET_FROM = 7.5;
    private static final double SHEET_TO = 8.5;
    /** Half of a block, and half of how thick a painting is, in sixteenths of a block. */
    private static final double HALF = 8;
    private static final double THICK = .5;
    /** The numbers of these sides. */
    private static final int NORTH = 4;
    private static final int SOUTH = 5;
    private static final String LEFT_HAND = "_lefthand";
    private static final String RIGHT_HAND = "_righthand";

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
        if (look.item().startsWith(ItemLook.BLOCK)) {
            return block(look.item().substring(ItemLook.BLOCK.length()));
        }
        if (look.item().startsWith(ItemLook.PAINTING)) {
            return painting(look.item().substring(ItemLook.PAINTING.length()).split(":", 3));
        }
        List<Quad> quads = new ArrayList<>();
        for (ItemModels.Part part : this.items.of(look)) {
            quads.addAll(part.drawn() == null ? of(part, look.place()) : drawn(part, look.place(), null));
        }
        return quads;
    }

    /** A block as it is on its own, such as in a display. @param state its name and properties */
    private @NotNull List<Quad> block(@NotNull String state) {
        int from = state.indexOf('[');
        String name = from < 0 ? state : state.substring(0, from);
        String plain = name.replace("minecraft:", "");
        Map<String, String> properties = new HashMap<>();
        for (String pair : from < 0 ? new String[0] : state.substring(from + 1, state.length() - 1).split(",")) {
            String[] parts = pair.split("=", 2);
            properties.put(parts[0], parts[parts.length - 1]);
        }
        List<Quad> quads = new ArrayList<>();
        JsonObject file = BlockStates.choose(this.assets.blockStates(name), properties);
        for (JsonObject variant : file == null ? List.<JsonObject>of() : BlockStates.variants(file, properties)) {
            quads.addAll(variant(variant, layer -> colour(Tints.of(plain, layer, properties))));
        }
        DrawnBlocks.parts(plain, properties).stream().filter(part -> hasPicture(part.picture())).forEach(part -> quads.addAll(part.model().quads(part.picture(), part.paint())));
        centre(quads);
        return quads;
    }

    private @NotNull List<Quad> variant(@NotNull JsonObject variant, @NotNull IntUnaryOperator tints) {
        String id = variant.get("model").getAsString();
        Map<String, String> textures = this.reader.textures(id);
        List<Quad> quads = new ArrayList<>();
        this.reader.elements(id).forEach(element -> addElement(element.getAsJsonObject(), textures, tints, quads));
        for (int axis = 0; axis < 3; axis++) {
            double turned = ModelReader.number(variant, String.valueOf((char) ('x' + axis)));
            for (Quad quad : quads) {
                Geometry.rotate(quad.corners, axis, -turned, ModelReader.MIDDLE);
            }
        }
        if (!variant.has("uvlock") || !variant.get("uvlock").getAsBoolean()) {
            return quads;
        }
        return quads.stream().map(quad -> new Quad(quad.corners, ShapeTable.lockedUv(quad.corners), quad.picture, quad.tint)).toList();
    }

    /** These are in no biome here, so they have the colours of plains. */
    private int colour(@NotNull Tints.Tint tint) {
        if (tint.paint() != Pictures.UNPAINTED) {
            return tint.paint();
        }
        if (Tints.isOfBiome(tint.shade())) {
            return this.items.paints().at("minecraft:plains", 0, 0).of(tint.shade());
        }
        int colour = 0;
        for (double part : Tints.SHADES[tint.shade()]) {
            colour = colour << 8 | (int) Math.round(part * 255);
        }
        return colour;
    }

    /** A picture that looks north, with wood around its edge and on its back, which shows through glass. @param parts how wide and high it is, and its name */
    private @NotNull List<Quad> painting(@NotNull String @NotNull [] parts) {
        double wide = Integer.parseInt(parts[0]) * HALF;
        double high = Integer.parseInt(parts[1]) * HALF;
        double[] from = {HALF - wide, HALF - high, HALF - THICK};
        double[] to = {HALF + wide, HALF + high, HALF + THICK};
        String picture = picture(inFolder(parts[2], "painting/"));
        String wood = picture("painting/back");
        List<Quad> quads = new ArrayList<>();
        for (int side = 0; side < NORTH && picture != null && wood != null; side++) {
            quads.add(new Quad(Geometry.corners(side, from, to), Geometry.uv(new double[] {0, 0, side < 2 ? 1 : 16, side < 2 ? 16 : 1}, 0), wood, WHITE));
        }
        if (picture != null) {
            quads.add(new Quad(Geometry.corners(NORTH, from, to), Geometry.uv(new double[] {0, 0, 16, 16}, 0), picture, WHITE));
        }
        if (picture != null && wood != null) {
            quads.add(new Quad(Geometry.corners(SOUTH, from, to), Geometry.uv(new double[] {0, 0, 16, 16}, 0), wood, WHITE));
        }
        centre(quads);
        return quads;
    }

    private static @NotNull String inFolder(@NotNull String name, @NotNull String folder) {
        int colon = name.indexOf(':');
        return name.substring(0, colon + 1) + folder + name.substring(colon + 1);
    }

    /** From sixteenths of a block to blocks, from the middle on. */
    private static void centre(@NotNull List<Quad> quads) {
        for (Quad quad : quads) {
            hold(quad.corners, quad.uv, null);
        }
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
        elements.forEach(element -> addElement(element.getAsJsonObject(), textures, tint -> tint < part.tints().size() ? part.tints().get(tint) : WHITE, quads));
        hold(quads, part.model(), place);
        return quads;
    }

    /** One that the game draws by code. Empty for what is not known here. @param ownSkin the picture that a player's head wears, or null */
    @NotNull List<Quad> drawn(@NotNull ItemModels.Part part, @NotNull String place, @Nullable String ownSkin) {
        JsonObject what = part.drawn();
        String kind = text(what, "type");
        String picture = text(what, "texture");
        BoxModel model = switch (kind) {
            case "player_head" -> DrawnModels.skull("player").turned(0, 180, 0).moved(8, 0, 8);
            case "head" -> DrawnModels.skull(text(what, "kind")).turned(0, 180, 0).moved(8, 0, 8);
            case "chest" -> DrawnModels.CHEST;
            case "shulker_box" -> DrawnModels.SHULKER_BOX.moved(8, 8, 8);
            default -> null;
        };
        String wanted = switch (kind) {
            case "player_head" -> ownSkin != null ? ownSkin : DrawnBlocks.skullPicture("player");
            case "head" -> DrawnBlocks.skullPicture(text(what, "kind"));
            case "chest" -> "entity/chest/" + picture;
            default -> "entity/shulker/" + picture;
        };
        if (model == null || !hasPicture(wanted)) {
            return List.of();
        }
        List<Quad> quads = model.quads(wanted, Pictures.UNPAINTED);
        hold(quads, part.model(), place);
        return quads;
    }

    private boolean hasPicture(@Nullable String name) {
        return name != null && (this.pictures.containsKey(name) || picture(name) != null);
    }

    private static @NotNull String text(@NotNull JsonObject from, @NotNull String name) {
        return from.has(name) ? from.get(name).getAsString().replace("minecraft:", "") : "";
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
                            @NotNull IntUnaryOperator tints, @NotNull List<Quad> into) {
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
                    tint >= 0 ? tints.applyAsInt(tint) : WHITE));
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
                return place.endsWith(LEFT_HAND) ? otherHand(display.getAsJsonObject(place)) : display.getAsJsonObject(place);
            }
        }
        return place.endsWith(LEFT_HAND) ? otherHand(held(model, place.replace(LEFT_HAND, RIGHT_HAND))) : null;
    }

    /** The game mirrors what models say of the left hand, and takes the right one where they say nothing of it. */
    private static @Nullable JsonObject otherHand(@Nullable JsonObject held) {
        if (held == null) {
            return null;
        }
        double[] move = numbers(held, "translation", 0);
        double[] turn = numbers(held, "rotation", 0);
        JsonObject other = held.deepCopy();
        other.add("translation", list(-move[0], move[1], move[2]));
        other.add("rotation", list(turn[0], -turn[1], -turn[2]));
        return other;
    }

    private static @NotNull JsonArray list(double @NotNull ... numbers) {
        JsonArray list = new JsonArray();
        for (double number : numbers) {
            list.add(number);
        }
        return list;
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
