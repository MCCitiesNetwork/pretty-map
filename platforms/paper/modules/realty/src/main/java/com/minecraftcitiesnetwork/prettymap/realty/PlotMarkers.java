package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Says what somebody who wants a plot has to know. */
record PlotMarkers(@NotNull RealtySettings settings, @NotNull Messages messages) {

    /** Whether a plot may be on the map, before anybody asks the database what is offered. @param world all names of its world */
    boolean mayShow(@NotNull List<String> world, @NotNull String plot) {
        return this.settings.filter().showsAll() || this.settings.filter().shows(world, List.of(), List.of("plot:" + plot));
    }

    /** @param shape its form, without anything else. @param offer of a kind that is shown */
    @NotNull Marker of(@NotNull Marker.Builder shape, @NotNull String world, @NotNull String plot, @NotNull Offer offer) {
        Map<String, String> values = new HashMap<>(Map.of("plot", plot, "world", world, "time", offer.time() == null ? "" : inWords(offer.time()),
                "listing", this.settings.listing().of(world, plot)));
        if (offer.price() != null) {
            values.put("price", this.settings.currency().of(offer.price(), this.messages.language()));
        }
        CardText text = this.settings.texts().of(offer);
        int colour = this.settings.colours().get(offer.kind());
        return shape.label(text.title(values)).detail(text.details(values, Marker::plain)).colour(colour)
                .fill(colour, this.settings.opacity()).width(this.settings.width()).distance(0, this.settings.farthest()).build();
    }

    private @NotNull String inWords(@NotNull Duration time) {
        if (time.toDays() > 0 && time.toHoursPart() == 0) {
            return this.messages.count("cards.day", time.toDays());
        }
        return time.toHours() > 0 ? this.messages.count("cards.hour", time.toHours())
                : this.messages.count("cards.minute", Math.max(1, time.toMinutes()));
    }
}
