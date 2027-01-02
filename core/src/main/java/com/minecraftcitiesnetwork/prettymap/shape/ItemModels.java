package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the models of an item in the descriptions that resource packs have of them. */
final class ItemModels {

    private static final int WHITE = 0xffffff;

    private final Assets assets;
    /** The game's own maps of colours, once somebody needs them. */
    private @Nullable BiomePaints paints;

    /**
     * @param model what it looks like, or for what the game draws by code only how that is held
     * @param tints the colour for each {@code tintindex} of the model
     * @param drawn what the game draws by code, or null
     */
    record Part(@NotNull String model, @NotNull List<Integer> tints, @Nullable JsonObject drawn) {
    }

    ItemModels(@NotNull Assets assets) {
        this.assets = assets;
    }

    /** Empty when the packs know nothing of the item. */
    @NotNull List<Part> of(@NotNull ItemLook look) {
        JsonObject file = this.assets.item(look.item());
        List<Part> found = new ArrayList<>();
        if (file != null && file.has("model")) {
            collect(file.getAsJsonObject("model"), look, found);
        }
        return found;
    }

    private void collect(@Nullable JsonObject model, @NotNull ItemLook look, @NotNull List<Part> found) {
        if (model == null || !model.has("type")) {
            return;
        }
        switch (text(model, "type")) {
            case "model" -> found.add(new Part(model.get("model").getAsString(), tints(model, look), null));
            case "special" -> found.add(new Part(model.get("base").getAsString(), List.of(), model.getAsJsonObject("model")));
            case "composite" -> model.getAsJsonArray("models")
                    .forEach(part -> collect(part.getAsJsonObject(), look, found));
            case "condition" -> collect(model.getAsJsonObject(isMet(model, look) ? "on_true" : "on_false"), look, found);
            case "select" -> collect(chosen(model, look), look, found);
            case "range_dispatch" -> collect(inRange(model, look), look, found);
            default -> { }
        }
    }

    /** Nobody uses, bends or breaks what stands in the world, so only its colour can make a difference. */
    private static boolean isMet(@NotNull JsonObject model, @NotNull ItemLook look) {
        return text(model, "property").equals("has_component") && text(model, "component").equals("dyed_color")
                && look.dye() >= 0;
    }

    private static @Nullable JsonObject chosen(@NotNull JsonObject model, @NotNull ItemLook look) {
        boolean isPlace = text(model, "property").equals("display_context");
        for (JsonElement element : model.getAsJsonArray("cases")) {
            JsonObject one = element.getAsJsonObject();
            JsonElement when = one.get("when");
            boolean isIt = when.isJsonArray() ? when.getAsJsonArray().asList().stream()
                    .anyMatch(name -> name.getAsString().equals(look.place()))
                    : when.isJsonPrimitive() && when.getAsString().equals(look.place());
            if (isPlace && isIt) {
                return one.getAsJsonObject("model");
            }
        }
        return model.getAsJsonObject("fallback");
    }

    private static @Nullable JsonObject inRange(@NotNull JsonObject model, @NotNull ItemLook look) {
        float number = text(model, "property").equals("custom_model_data")
                ? look.number() * (model.has("scale") ? model.get("scale").getAsFloat() : 1) : 0;
        JsonObject best = model.getAsJsonObject("fallback");
        float highest = Float.NEGATIVE_INFINITY;
        for (JsonElement element : model.getAsJsonArray("entries")) {
            JsonObject one = element.getAsJsonObject();
            float from = one.get("threshold").getAsFloat();
            if (from <= number && from >= highest) {
                highest = from;
                best = one.getAsJsonObject("model");
            }
        }
        return best;
    }

    private @NotNull List<Integer> tints(@NotNull JsonObject model, @NotNull ItemLook look) {
        List<Integer> tints = new ArrayList<>();
        JsonArray all = model.has("tints") ? model.getAsJsonArray("tints") : new JsonArray();
        for (JsonElement element : all) {
            JsonObject tint = element.getAsJsonObject();
            if (text(tint, "type").equals("grass")) {
                tints.add(grass(tint));
                continue;
            }
            boolean isDye = Set.of("dye", "potion").contains(text(tint, "type"));
            JsonElement own = tint.get(tint.has("value") ? "value" : "default");
            tints.add(isDye && look.dye() >= 0 ? look.dye() : own == null ? WHITE : colour(own));
        }
        return tints;
    }

    private int grass(@NotNull JsonObject tint) {
        return paints().grass(tint.get("temperature").getAsFloat(), tint.get("downfall").getAsFloat());
    }

    @NotNull BiomePaints paints() {
        if (this.paints == null) {
            this.paints = new BiomePaints(this.assets, Map.of());
        }
        return this.paints;
    }

    /** Colours stand there as one number, or as three from 0 to 1. */
    private static int colour(@NotNull JsonElement colour) {
        if (!colour.isJsonArray()) {
            return colour.getAsInt() & WHITE;
        }
        int number = 0;
        for (JsonElement part : colour.getAsJsonArray()) {
            number = number << 8 | Math.clamp(Math.round(part.getAsFloat() * 255), 0, 255);
        }
        return number;
    }

    private static @NotNull String text(@NotNull JsonObject from, @NotNull String name) {
        return from.has(name) ? from.get(name).getAsString().replace("minecraft:", "") : "";
    }
}
