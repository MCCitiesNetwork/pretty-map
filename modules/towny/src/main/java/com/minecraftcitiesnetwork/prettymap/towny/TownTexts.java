package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** The words that the owner of the server wants for everything on the map. */
record TownTexts(@NotNull CardText town, @NotNull CardText nation, @NotNull CardText outpost, @NotNull CardText plot,
                 @NotNull CardText forSale) {

    private static final List<String> TOWN = List.of("**In ruins since:** {ruined}", "**Nation:** {nation}", "**Mayor:** {mayor}",
            "**Residents:** {residents}", "**Size:** {size}", "**Founded:** {founded}", "**Anybody can join:** {open}",
            "**Open to visitors:** {public}", "**Bank:** {bank}", "**Who lives here:** {names}", "**Go there:** /t spawn {spawn}");
    private static final List<String> NATION = List.of("**Leader:** {leader}", "**Capital:** {capital}", "**Towns:** {towns}",
            "**Residents:** {residents}", "**Size:** {size}", "**Founded:** {founded}", "**Allies:** {allies}",
            "**Enemies:** {enemies}", "**Bank:** {bank}");
    private static final List<String> PLOT = List.of("**Price:** {price}", "**Kind:** {kind}", "**Name:** {plot}",
            "**Owner:** {owner}", "**Town:** {town}");

    static @NotNull TownTexts read(@NotNull ConfigurationNode texts, @NotNull SettingReader reader) {
        List<String> town = reader.list(texts.node("town-details"), TOWN);
        List<String> plot = reader.list(texts.node("plot-details"), PLOT);
        return new TownTexts(new CardText(texts.node("town").getString("{town}"), town),
                new CardText(texts.node("nation").getString("{nation}"), reader.list(texts.node("nation-details"), NATION)),
                new CardText(texts.node("outpost").getString("Outpost of {town}"), town),
                new CardText(texts.node("plot").getString("{kind}"), plot),
                new CardText(texts.node("for-sale").getString("Plot for sale"), plot));
    }

    /** Whether any text has a place for this. What takes time to find out is asked for only then. */
    boolean want(@NotNull String word) {
        return Stream.of(this.town, this.nation, this.outpost, this.plot, this.forSale)
                .flatMap(text -> Stream.concat(Stream.of(text.title()), text.details().stream()))
                .anyMatch(line -> line.contains("{" + word + "}"));
    }
}
