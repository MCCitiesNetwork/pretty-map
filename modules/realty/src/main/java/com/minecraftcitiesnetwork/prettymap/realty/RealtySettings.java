package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param colours of the kinds that are shown. A kind without one is left out
 * @param walls plots higher than this lie flat on the ground
 * @param secondsBetweenAll how often all plots are read even if nothing was heard
 */
record RealtySettings(@NotNull Map<Offer.Kind, Integer> colours, @NotNull ShownFilter filter, double width, double opacity,
                      double farthest, int walls, @NotNull Listing listing, @NotNull PlotTexts texts, @NotNull Currency currency,
                      int secondsBetweenAll) {

    /** Plots taller than this are land from deep below to the sky. As a box they would hide the city. */
    private static final int TALL = 100;
    private static final int ALWAYS_FLAT = -1;
    /** Each round asks the database about every region. */
    private static final int LEAST_SECONDS = 60;

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull RealtySettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        Map<Offer.Kind, Integer> colours = new EnumMap<>(Offer.Kind.class);
        for (Offer.Kind kind : Offer.Kind.values()) {
            if (file.node(kind.setting()).getBoolean(kind != Offer.Kind.NONE)) {
                colours.put(kind, Objects.requireNonNull(reader.colour(file.node("colours", kind.setting()), kind.usualColour())));
            }
        }
        return new RealtySettings(Map.copyOf(colours), ShownFilter.read(file, reader), file.node("width").getDouble(2),
                file.node("opacity").getDouble(.25), file.node("farthest").getDouble(600),
                Boolean.FALSE.equals(file.node("walls").raw()) ? ALWAYS_FLAT : Math.max(ALWAYS_FLAT, file.node("walls").getInt(TALL)),
                new Listing(file.node("listing").getString("")), PlotTexts.read(file.node("texts"), reader),
                Currency.read(file, reader, "${amount}"), Math.max(LEAST_SECONDS, file.node("read-again-after").getInt(3600)));
    }
}
