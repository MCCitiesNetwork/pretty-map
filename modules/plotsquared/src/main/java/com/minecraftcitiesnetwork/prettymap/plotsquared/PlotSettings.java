package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param mostFree       how many free plots to show in each area
 * @param showsOwners    whether everybody may see whose a plot is
 * @param showsTrusted   whether everybody may see who else may build there
 * @param showsDenied    whether everybody may see who may not go there
 * @param hidesFromAfar  whether plots show only from as near as {@code farthest}
 * @param farthestNames  from how near names show. 0 when there are none
 * @param secondsBetweenAll how often everything is read even if nothing was heard
 */
record PlotSettings(@NotNull Map<PlotLayer, Head> layers, int mostFree, boolean showsOwners, boolean showsTrusted, boolean showsDenied,
                    @NotNull ShownFilter filter, @NotNull PlotColours colours, double width, double opacity, boolean hidesFromAfar,
                    double farthest, double farthestNames, @NotNull PlotTexts texts, @NotNull Currency currency, int secondsBetweenAll) {

    private static final int BLUE = 0x339AF0;
    private static final int WHITE = 0xF1F3F5;
    private static final int GREY = 0x868E96;
    private static final int GREEN = 0x40C057;

    /** What stands in the page's list of layers. */
    record Head(@NotNull String name, boolean isShownAtFirst) {
    }

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull PlotSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        Map<PlotLayer, Head> layers = new EnumMap<>(PlotLayer.class);
        for (PlotLayer layer : PlotLayer.values()) {
            ConfigurationNode of = file.node("layers", layer.setting());
            String name = of.node("name").getString("").strip();
            layers.put(layer, new Head(name.isEmpty() ? layer.usualName() : name,
                    of.node("shown-at-first").getBoolean(layer.isUsuallyShown())));
        }
        boolean showsOwners = file.node("owners").getBoolean(true);
        ConfigurationNode colours = file.node("colours");
        return new PlotSettings(Map.copyOf(layers), Math.max(0, file.node("most-free-plots").getInt(1000)), showsOwners,
                file.node("trusted").getBoolean(false), file.node("denied").getBoolean(false), ShownFilter.read(file, reader),
                new PlotColours(reader.colour(colours.node("plots"), BLUE), reader.colour(colours.node("free-plots"), WHITE),
                        colourOrNone(colours.node("server-plots"), reader, GREY), colourOrNone(colours.node("for-sale"), reader, GREEN),
                        colourOrNone(colours.node("done"), reader, null),
                        // Colours would tell which plots belong to the same player
                        showsOwners && colours.node("one-for-each-owner").getBoolean(true),
                        showsOwners ? reader.colours(colours.node("of-owners")) : Map.of(),
                        reader.colours(colours.node("of-plots")), reader.colours(colours.node("of-worlds"))),
                file.node("width").getDouble(2), file.node("opacity").getDouble(.25), file.node("hide-from-afar").getBoolean(false),
                file.node("farthest").getDouble(2500), Math.max(0, file.node("farthest-names").getDouble(600)),
                PlotTexts.read(file.node("texts"), reader), Currency.read(file, reader, "${amount}"),
                Math.max(1, file.node("read-again-after").getInt(10)));
    }

    private static @Nullable Integer colourOrNone(@NotNull ConfigurationNode from, @NotNull SettingReader reader, @Nullable Integer usual) {
        return "none".equals(from.getString()) ? null : reader.colour(from, usual);
    }
}
