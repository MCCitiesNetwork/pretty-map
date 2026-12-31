package com.minecraftcitiesnetwork.prettymap.settings;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Writes down what pages know of the settings. What is newer than the page's first settings is told only when it is not as usual. */
public final class PageNews {

    private static final int HUNDRED = 100;
    private static final int USUAL_CLOCK = 24;
    /** Layers that the page makes itself. All others are of markers: MarkerNews sees to those, and pages need not hear of them. */
    private static final Set<String> OWN = Set.of(":players", ":colours", ":lines", ":sea", ":maps", ":time", ":globe", ":under-roofs");

    private PageNews() {
    }

    public static @NotNull JsonObject of(@NotNull PageSettings page) {
        JsonObject json = new JsonObject();
        json.addProperty("title", page.title());
        json.addProperty("onlyFlat", page.onlyFlat());
        json.addProperty("timeOfDay", page.timeOfDay());
        json.addProperty("iconNames", page.iconNames());
        json.addProperty("iconNamesSide", page.iconNamesSide());
        json.addProperty("copyCoordinatesAs", page.copyCoordinatesAs());
        add(json, "copyHeightsAs", page.copyHeightsAs(), PageSettings.X_Y_Z);
        LookSettings look = page.look();
        add(json, "theme", look.theme(), LookSettings.DEVICE);
        add(json, "accent", look.accentColour(), null);
        add(json, "accentDark", look.accentColourDark(), null);
        add(json, "website", look.website(), null);
        add(json, "logo", look.logo(), null);
        if (!look.hide().isEmpty()) {
            json.add("hide", new Gson().toJsonTree(look.hide()));
        }
        addLayers(json, page.layers());
        ReliefSettings relief = page.relief();
        add(json, "nightBrightness", relief.nightBrightness(), HUNDRED);
        add(json, "lampColour", relief.lampColour(), null);
        add(json, "contourStep", relief.contourStep(), ReliefSettings.USUAL_STEP);
        if (!relief.heightColours().isEmpty()) {
            json.add("heightColours", new Gson().toJsonTree(relief.heightColours()));
        }
        add(json, "heightRange", relief.heightRange(), ReliefSettings.USUAL_RANGE);
        ViewSettings view = page.view();
        add(json, "steepest", view.steepest(), ViewSettings.USUAL_STEEPEST);
        if (view.cameraUnderRoofs()) {
            json.addProperty("cameraUnderRoofs", true);
        }
        add(json, "wheelSpeed", view.wheelSpeed(), HUNDRED);
        add(json, "iconSize", view.iconSize(), HUNDRED);
        add(json, "nameSize", view.nameSize(), HUNDRED);
        add(json, "detail", view.detail(), ViewSettings.USUAL_DETAIL);
        return json;
    }

    /** Adds the texts, as far as they are not those that the page itself knows. */
    public static void add(@NotNull JsonObject json, @NotNull Messages messages) {
        if (!messages.changed().isEmpty()) {
            json.add("texts", new Gson().toJsonTree(messages.changed()));
        }
        add(json, "language", messages.language().toLanguageTag(), "en");
        add(json, "clock", messages.clock(), USUAL_CLOCK);
    }

    /** Adds how a world looks to what pages know of it. */
    public static void add(@NotNull JsonObject json, @NotNull WorldSettings world) {
        WorldLook look = world.look();
        add(json, "sky", look.sky(), null);
        add(json, "brightness", look.brightness(), HUNDRED);
        add(json, "haze", look.haze(), HUNDRED);
        add(json, "nearest", look.nearest(), 0);
        // How a world curves is worked out from how far away one can be
        add(json, "farthest", world.globe() == null ? look.farthest() : 0, 0);
    }

    private static void addLayers(@NotNull JsonObject json, @NotNull Map<String, LayerSettings> layers) {
        Map<String, LayerSettings> own = new TreeMap<>(layers);
        own.keySet().retainAll(OWN);
        if (!own.isEmpty()) {
            json.add("layers", new Gson().toJsonTree(own));
        }
    }

    private static void add(@NotNull JsonObject json, @NotNull String name, @Nullable String value, @Nullable String usual) {
        if (value != null && !value.equals(usual)) {
            json.addProperty(name, value);
        }
    }

    private static void add(@NotNull JsonObject json, @NotNull String name, int value, int usual) {
        if (value != usual) {
            json.addProperty(name, value);
        }
    }
}
