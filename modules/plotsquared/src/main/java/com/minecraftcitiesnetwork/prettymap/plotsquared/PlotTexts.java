package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** The words that the owner of the server wants for each kind of plot. */
record PlotTexts(@NotNull CardText plot, @NotNull CardText withAlias, @NotNull CardText free) {

    private static final List<String> DETAILS = List.of("**Plot:** {id}", "**Owner:** {owner}", "**For sale:** {price}", "**Size:** {size}",
            "**Merged:** {plots}", "**Rating:** {rating}", "**Finished:** {done}", "**Claimed:** {claimed}", "**About:** {description}",
            "**Trusted:** {trusted}", "**Members:** {members}", "**Denied:** {denied}", "**Go there:** /plot visit {visit}");
    private static final List<String> FREE = List.of("**Size:** {size}", "**Price:** {price}",
            "**Make it yours:** stand on it and type /plot claim");

    static @NotNull PlotTexts read(@NotNull ConfigurationNode texts, @NotNull SettingReader reader) {
        List<String> details = reader.list(texts.node("details"), DETAILS);
        return new PlotTexts(new CardText(texts.node("plot").getString("Plot {id}"), details),
                new CardText(texts.node("plot-with-alias").getString("{alias}"), details),
                new CardText(texts.node("free-plot").getString("Free plot {id}"), reader.list(texts.node("free-details"), FREE)));
    }
}
