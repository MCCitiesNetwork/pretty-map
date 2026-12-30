package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsLeaders   whether everybody may see who leads and founded towns and nations
 * @param showsResidents whether everybody may see who lives where, has which rank and owns which plot
 * @param showsMoney     whether everybody may see what is in banks, taxes and upkeep
 * @param areNamesShown  whether names always stand at icons, and not only under the mouse
 * @param nearestNations from how far away on the names of nations show
 * @param secondsBetweenAll how often everything is read even if nothing was heard
 */
record TownSettings(@NotNull Map<TownLayer, Head> layers, boolean showsLeaders, boolean showsResidents, boolean showsMoney,
                    @NotNull PlotKinds plots, @NotNull ShownFilter filter, boolean hasColoursOfTowny, int colourWithoutNation,
                    @NotNull Map<String, String> icons, boolean areNamesShown, double width, double opacity, double size, double farthestTowns,
                    double farthestOutposts, double farthestPlots, double nearestNations, @NotNull TownTexts texts,
                    @NotNull Currency currency, int secondsBetweenAll) {

    static final String TOWN = "town";
    static final String CAPITAL = "capital";
    static final String RUINED = "ruined";
    static final String OUTPOST = "outpost";
    private static final int GREY = 0x868E96;

    /** What stands in the page's list of layers. */
    record Head(@NotNull String name, boolean isShownAtFirst) {
    }

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull TownSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        Map<TownLayer, Head> layers = new EnumMap<>(TownLayer.class);
        for (TownLayer layer : TownLayer.values()) {
            ConfigurationNode of = file.node("layers", layer.setting());
            String name = of.node("name").getString("").strip();
            layers.put(layer, new Head(name.isEmpty() ? layer.usualName() : name,
                    of.node("shown-at-first").getBoolean(layer.isUsuallyShown())));
        }
        ConfigurationNode icons = file.node("icons");
        ConfigurationNode farthest = file.node("farthest");
        return new TownSettings(Map.copyOf(layers), file.node("leaders").getBoolean(true), file.node("residents").getBoolean(false),
                file.node("money").getBoolean(false), PlotKinds.read(file, reader), ShownFilter.read(file, reader),
                file.node("colours", "of-towny").getBoolean(true),
                reader.colour(file.node("colours", "without-nation"), GREY),
                Map.of(TOWN, icons.node(TOWN).getString(TOWN), CAPITAL, icons.node(CAPITAL).getString(CAPITAL),
                        RUINED, icons.node(RUINED).getString(RUINED), OUTPOST, icons.node(OUTPOST).getString(OUTPOST)),
                !file.node("icon-names").getString("always").equals("hover"),
                file.node("width").getDouble(2), file.node("opacity").getDouble(.25), file.node("size").getDouble(1),
                farthest.node("towns").getDouble(10_000), farthest.node("outposts").getDouble(2500),
                farthest.node("plots").getDouble(600), file.node("nearest-nations").getDouble(3000),
                TownTexts.read(file.node("texts"), reader), Currency.read(file, reader, "${amount}"),
                Math.max(1, file.node("read-again-after").getInt(30)));
    }
}
