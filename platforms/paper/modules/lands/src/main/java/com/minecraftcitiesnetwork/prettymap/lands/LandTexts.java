package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** The words that the owner of the server wants for lands and nations. */
record LandTexts(@NotNull CardText land, @NotNull CardText nation) {

    private static final List<String> LAND = List.of("{title}", "**Tag:** {tag}", "**Nation:** {nation}", "**Owner:** {owner}",
            "**Members:** {members}", "**Size:** {size}", "**Level:** {level}", "**Category:** {category}", "**Founded:** {founded}",
            "**Open to visitors:** {public}", "**Bank:** {bank}", "**Who is in it:** {names}", "**Go there:** /lands spawn {spawn}");
    private static final List<String> NATION = List.of("**Tag:** {tag}", "**Owner:** {owner}", "**Capital:** {capital}", "**Lands:** {lands}",
            "**Members:** {members}", "**Size:** {size}", "**Level:** {level}", "**Founded:** {founded}", "**Bank:** {bank}");

    static @NotNull LandTexts read(@NotNull ConfigurationNode texts, @NotNull SettingReader reader) {
        return new LandTexts(new CardText(texts.node("land").getString("{land}"), reader.list(texts.node("land-details"), LAND)),
                new CardText(texts.node("nation").getString("{nation}"), reader.list(texts.node("nation-details"), NATION)));
    }

    /** Whether any text has a place for this. What takes time to find out is asked for only then. */
    boolean want(@NotNull String word) {
        return Stream.of(this.land, this.nation).flatMap(text -> Stream.concat(Stream.of(text.title()), text.details().stream()))
                .anyMatch(line -> line.contains("{" + word + "}"));
    }
}
