package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** The words that the owner of the server wants: a title, a line for each kind of offer, and those below it. */
record PlotTexts(@NotNull String title, @NotNull String sale, @NotNull String auction, @NotNull String rent, @NotNull String none,
                 @NotNull List<String> details) {

    static @NotNull PlotTexts read(@NotNull ConfigurationNode texts, @NotNull SettingReader reader) {
        return new PlotTexts(texts.node("title").getString("{plot}"), texts.node("for-sale").getString("**For sale:** {price}"),
                texts.node("auction").getString("**Up for auction**"),
                texts.node("for-rent").getString("**For rent:** {price} for {time}"),
                texts.node("other-plots").getString("Not on offer"),
                reader.list(texts.node("details"), List.of("[See the listing]({listing})")));
    }

    @NotNull CardText of(@NotNull Offer offer) {
        String first = switch (offer.kind()) {
            case SALE -> offer.isAuction() ? this.auction : this.sale;
            case RENT -> this.rent;
            case NONE -> this.none;
        };
        return new CardText(this.title, Stream.concat(Stream.of(first), this.details.stream()).toList());
    }
}
